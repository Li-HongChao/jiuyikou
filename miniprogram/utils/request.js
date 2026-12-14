/**
 * 统一请求层。
 *
 * 后端约定（踩过坑，记在这）：
 *   1. HTTP 状态码恒为 200，业务成败只看 body.code —— 不能拿 statusCode 判断；
 *   2. Authorization 必须带 "Bearer " 前缀，裸 token 会被判 40101「登录已过期」；
 *   3. 40100 未登录 / 40101 过期 → 清 token 并回登录页；
 *   4. 50300 是 AI 不可用，属于可降级场景，由调用方决定是否 toast。
 */
const { BASE_URL } = require('../config/env')

const TOKEN_KEY = 'token'

let redirecting = false

/** 登录态失效：清本地 token 并回登录页（防抖，避免并发请求触发多次 reLaunch） */
function backToLogin() {
  if (redirecting) return
  redirecting = true
  wx.removeStorageSync(TOKEN_KEY)
  wx.reLaunch({
    url: '/pages/login/index',
    complete() {
      setTimeout(() => {
        redirecting = false
      }, 1200)
    }
  })
}

function getToken() {
  return wx.getStorageSync(TOKEN_KEY) || ''
}

function setToken(token) {
  wx.setStorageSync(TOKEN_KEY, token)
}

function clearToken() {
  wx.removeStorageSync(TOKEN_KEY)
}

function buildHeader(auth) {
  const header = { 'Content-Type': 'application/json' }
  const token = getToken()
  if (auth && token) header.Authorization = 'Bearer ' + token
  return header
}

function request(options) {
  const { url, method = 'GET', data, auth = true, silent = false } = options || {}

  return new Promise((resolve, reject) => {
    wx.request({
      url: BASE_URL + url,
      method,
      data,
      header: buildHeader(auth),
      timeout: 15000,
      success(res) {
        // 只有网关/代理层出错时 statusCode 才不是 200
        if (res.statusCode !== 200) {
          if (!silent) wx.showToast({ title: '网络异常(' + res.statusCode + ')', icon: 'none' })
          reject({ code: -1, msg: 'HTTP ' + res.statusCode })
          return
        }

        const body = res.data || {}
        if (body.code === 0) {
          resolve(body.data)
          return
        }

        if (body.code === 40100 || body.code === 40101) {
          backToLogin()
          reject(body)
          return
        }

        if (!silent) {
          wx.showToast({ title: body.msg || '操作失败', icon: 'none' })
        }
        reject(body)
      },
      fail(err) {
        if (!silent) wx.showToast({ title: '网络连接失败', icon: 'none' })
        reject({ code: -2, msg: (err && err.errMsg) || 'network error' })
      }
    })
  })
}

/** 上传图片（/ai/scan 用 multipart，字段名必须是 file） */
function upload(url, filePath, formData, options) {
  const { silent = false } = options || {}
  return new Promise((resolve, reject) => {
    wx.uploadFile({
      url: BASE_URL + url,
      filePath,
      name: 'file',
      formData: formData || {},
      header: { Authorization: 'Bearer ' + getToken() },
      timeout: 30000,
      success(res) {
        // uploadFile 的 data 是字符串，必须自己 parse
        let body = {}
        try {
          body = JSON.parse(res.data || '{}')
        } catch (e) {
          if (!silent) wx.showToast({ title: '返回格式异常', icon: 'none' })
          reject({ code: -3, msg: 'invalid json' })
          return
        }
        if (body.code === 0) {
          resolve(body.data)
          return
        }
        if (body.code === 40100 || body.code === 40101) {
          backToLogin()
          reject(body)
          return
        }
        if (!silent) wx.showToast({ title: body.msg || '上传失败', icon: 'none' })
        reject(body)
      },
      fail(err) {
        if (!silent) wx.showToast({ title: '上传失败', icon: 'none' })
        reject({ code: -2, msg: (err && err.errMsg) || 'upload error' })
      }
    })
  })
}

const get = (url, data, opts) => request(Object.assign({ url, data, method: 'GET' }, opts))
const post = (url, data, opts) => request(Object.assign({ url, data, method: 'POST' }, opts))
const put = (url, data, opts) => request(Object.assign({ url, data, method: 'PUT' }, opts))
const del = (url, data, opts) => request(Object.assign({ url, data, method: 'DELETE' }, opts))

module.exports = { get, post, put, del, upload, getToken, setToken, clearToken, backToLogin }
