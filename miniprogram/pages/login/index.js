/**
 * 登录页。
 *
 * 个人主体小程序拿不到手机号（微信不开放 getPhoneNumber），所以登录必然两步：
 *   第一步 wx.login → code → 后端换 openid：老用户直接进首页；
 *   第二步 新用户填手机号 + 短信验证码 → 建号（phone + openid 并存）→ 进首页。
 *
 * 两步共用同一个接口 /auth/login，第二步多带 bindTicket。
 */
const api = require('../../api/auth')
const env = require('../../config/env')
const { setToken, getToken } = require('../../utils/request')

const SMS_COOLDOWN = 60

Page({
  data: {
    step: 1, // 1=微信授权  2=绑定手机号
    agreed: false,
    loading: false,

    // 第二步的表单
    phone: '',
    smsCode: '',
    nickname: '',
    bindTicket: '',
    countdown: 0,
    sending: false,

    allowDevLogin: env.ALLOW_DEV_LOGIN,
    devPhone: env.DEV_PHONE
  },

  onLoad() {
    // 已有登录态直接进首页，避免每次冷启动闪一下登录页
    if (getToken()) {
      wx.reLaunch({ url: '/pages/index/index' })
    }
  },

  onUnload() {
    if (this.timer) clearInterval(this.timer)
  },

  toggleAgree() {
    this.setData({ agreed: !this.data.agreed })
  },

  /** 第一步：微信静默登录 */
  onWechatLogin() {
    if (!this.data.agreed) {
      wx.showToast({ title: '请先阅读并同意用户协议', icon: 'none' })
      return
    }
    if (this.data.loading) return
    this.setData({ loading: true })

    wx.login({
      success: (res) => {
        if (!res.code) {
          this.setData({ loading: false })
          wx.showToast({ title: '微信登录失败，请重试', icon: 'none' })
          return
        }
        api
          .login({ loginType: 'wechat', code: res.code })
          .then((data) => this.handleLoginResult(data))
          .catch(() => this.setData({ loading: false }))
      },
      fail: () => {
        this.setData({ loading: false })
        wx.showToast({ title: '微信登录失败，请重试', icon: 'none' })
      }
    })
  },

  /** 开发模式登录：走后端 dev 通道，固定测试手机号，方便联调 */
  onDevLogin() {
    if (this.data.loading) return
    this.setData({ loading: true, agreed: true })
    api
      .login({
        loginType: 'wechat',
        code: 'dev',
        phoneCode: 'dev',
        phone: env.DEV_PHONE
      })
      .then((data) => this.handleLoginResult(data))
      .catch(() => this.setData({ loading: false }))
  },

  /** 统一处理登录返回：要么给 token，要么让用户绑手机号 */
  handleLoginResult(data) {
    if (data && data.needBindPhone) {
      this.setData({
        step: 2,
        bindTicket: data.bindTicket,
        loading: false,
        phone: '',
        smsCode: ''
      })
      return
    }
    if (data && data.accessToken) {
      setToken(data.accessToken)
      wx.reLaunch({ url: '/pages/index/index' })
      return
    }
    this.setData({ loading: false })
    wx.showToast({ title: '登录返回异常', icon: 'none' })
  },

  onPhoneInput(e) {
    this.setData({ phone: e.detail.value })
  },

  onSmsInput(e) {
    this.setData({ smsCode: e.detail.value })
  },

  onNicknameInput(e) {
    this.setData({ nickname: e.detail.value })
  },

  /** 发送短信验证码（dev 环境不真发，固定 123456，后端日志里能看到） */
  onSendSms() {
    const phone = this.data.phone.trim()
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      wx.showToast({ title: '请输入正确的手机号', icon: 'none' })
      return
    }
    if (this.data.sending || this.data.countdown > 0) return
    this.setData({ sending: true })

    api
      .sendSmsCode(phone)
      .then(() => {
        this.setData({ sending: false, countdown: SMS_COOLDOWN })
        wx.showToast({ title: '验证码已发送', icon: 'none' })
        this.timer = setInterval(() => {
          const next = this.data.countdown - 1
          this.setData({ countdown: next })
          if (next <= 0) clearInterval(this.timer)
        }, 1000)
      })
      .catch(() => this.setData({ sending: false }))
  },

  /** 第二步：绑定手机号完成建号 */
  onBindPhone() {
    const phone = this.data.phone.trim()
    const smsCode = this.data.smsCode.trim()

    if (!/^1[3-9]\d{9}$/.test(phone)) {
      wx.showToast({ title: '请输入正确的手机号', icon: 'none' })
      return
    }
    if (smsCode.length !== 6) {
      wx.showToast({ title: '请输入 6 位验证码', icon: 'none' })
      return
    }
    if (this.data.loading) return
    this.setData({ loading: true })

    api
      .login({
        loginType: 'wechat',
        bindTicket: this.data.bindTicket,
        phone,
        smsCode,
        nickname: this.data.nickname.trim() || undefined
      })
      .then((data) => this.handleLoginResult(data))
      .catch((err) => {
        this.setData({ loading: false })
        // 凭证过期（5 分钟）只能重来一次微信授权
        if (err && err.msg && err.msg.indexOf('绑定凭证') >= 0) {
          this.setData({ step: 1, bindTicket: '', countdown: 0 })
        }
      })
  },

  onBackToStep1() {
    this.setData({ step: 1, bindTicket: '', phone: '', smsCode: '' })
  },

  onOpenAgreement() {
    wx.showModal({
      title: '用户协议与隐私政策',
      content:
        '本小程序用于记录饮食与体重数据，数据仅存储在你自己的账号下。拍照识别会上传图片用于识别食材，不会用于其他用途。',
      showCancel: false,
      confirmText: '我知道了'
    })
  }
})
