/**
 * 认证与档案。
 *
 * 登录分两步（个人主体小程序）：
 *   第一步 login({loginType:'wechat', code}) → 需要绑定时返回 {needBindPhone:true, bindTicket}
 *   第二步 login({loginType:'wechat', bindTicket, phone, smsCode}) → 返回 accessToken
 */
const { post, get, put } = require('../utils/request')

/** 统一登录入口（三步形态见文件头注释） */
function login(payload) {
  return post('/auth/login', payload, { auth: false })
}

/** 发送短信验证码（dev 环境不真发，固定 123456） */
function sendSmsCode(phone) {
  return post('/auth/sms-code', { phone }, { auth: false })
}

/** 当前用户完整档案 */
function me() {
  return get('/auth/me')
}

/** 退出登录 */
function logout() {
  return post('/auth/logout')
}

/** 更新档案（传什么改什么） */
function updateProfile(payload) {
  return put('/user/profile', payload)
}

/** 按当前档案显式重算目标摄入（TDEE-500，下限 1200） */
function recalcGoal() {
  return post('/user/recalc-goal')
}

module.exports = { login, sendSmsCode, me, logout, updateProfile, recalcGoal }
