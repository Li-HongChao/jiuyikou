/**
 * 我的。
 *
 * 数据全部来自 /auth/me（UserVO），目标摄入再补一次 /record/summary（mealTarget 只在那有）。
 * 这里不做编辑：档案编辑统一放设置页，避免同字段两处入口产生不一致。
 */
const authApi = require('../../api/auth')
const recordApi = require('../../api/record')
const foodApi = require('../../api/food')
const fmt = require('../../utils/format')
const { getToken, clearToken } = require('../../utils/request')

Page({
  data: {
    user: {},
    goalIntake: 0,
    personalFoodCount: 0,
    pendingCount: 0,
    nicknameInitial: '豆'
  },

  onShow() {
    if (!getToken()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    this.loadAll()
  },

  onPullDownRefresh() {
    this.loadAll().then(() => wx.stopPullDownRefresh())
  },

  loadAll() {
    const today = fmt.toDateStr()
    return Promise.all([
      authApi.me(),
      recordApi.summary(today).catch(() => ({})),
      foodApi.myList().catch(() => []),
      require('../../api/shopping').list().catch(() => ({ groups: [] }))
    ])
      .then(([user, summary, myFoods, shopping]) => {
        // 待购 = 所有清单里未勾选的项
        const groups = (shopping && shopping.groups) || []
        const pendingCount = groups.reduce((sum, g) => {
          return sum + (g.items || []).filter((i) => !i.bought).length
        }, 0)
        const nickname = (user && user.nickname) || '豆友'
        this.setData({
          user: user || {},
          goalIntake: (summary && summary.goalIntake) || (user && user.goalIntake) || 0,
          personalFoodCount: (myFoods || []).length,
          pendingCount,
          nicknameInitial: nickname.slice(0, 1)
        })
      })
      .catch(() => {})
  },

  goBody() {
    wx.navigateTo({ url: '/pages/body/index' })
  },

  goTrend() {
    // 趋势是 tabBar 页，只能 switchTab
    wx.switchTab({ url: '/pages/trend/index' })
  },

  goShopping() {
    wx.navigateTo({ url: '/pages/shopping/index' })
  },

  goSettings() {
    wx.navigateTo({ url: '/pages/settings/index' })
  },

  onLogout() {
    wx.showModal({
      title: '退出登录？',
      content: '退出后需要重新微信授权登录',
      confirmColor: '#EF4444',
      success: (res) => {
        if (!res.confirm) return
        // 服务端登出失败也要清本地，否则用户会卡在“点了没反应”
        authApi
          .logout()
          .catch(() => {})
          .then(() => {
            clearToken()
            wx.reLaunch({ url: '/pages/login/index' })
          })
      }
    })
  }
})
