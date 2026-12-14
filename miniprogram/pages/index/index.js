/**
 * 首页 · 今日热量。
 *
 * 后端没有 /home/overview（v1.3 明确不做，由前端本地合成），
 * 所以这里并发拉 4 个接口再合并：汇总 / 记录 / 运动 / 档案。
 */
const recordApi = require('../../api/record')
const sportApi = require('../../api/sport')
const authApi = require('../../api/auth')
const fmt = require('../../utils/format')
const { getToken } = require('../../utils/request')

const MEALS = ['breakfast', 'lunch', 'dinner', 'snack']

Page({
  data: {
    ready: false,
    today: '',
    greeting: '',
    /** 顶部补偿：状态栏高度 + 44px 导航栏（自定义导航必须自己让出这一截） */
    topPad: 60,

    intake: 0,
    goal: 0,
    burn: 0,
    left: 0,
    recordCount: 0,

    /** 三餐进度：[{code,label,intake,target,percent,over}] */
    meals: [],
    exercises: [],
    recent: [],

    user: null
  },

  onLoad() {
    const today = fmt.toDateStr()
    this.setData({
      today,
      greeting: this.buildGreeting(),
      topPad: this.computeTopPad()
    })
  },

  /**
   * 顶部让位高度 = 状态栏 + 导航栏。
   *
   * 原来写死 (statusBarHeight || 20) + 52，模拟器取不到 statusBarHeight 时
   * 走 fallback 20，和真机差了状态栏那几十 px，控件就被胶囊挤压。
   * 改成用胶囊按钮反推导航栏高度：navBar = (menu.top - statusBar) * 2 + menu.height，
   * 这样真机和各尺寸模拟器都一致。
   */
  computeTopPad() {
    let statusBar = 20
    let navBar = 44
    try {
      const info = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync()
      if (info && info.statusBarHeight) statusBar = info.statusBarHeight
      const menu = wx.getMenuButtonBoundingClientRect && wx.getMenuButtonBoundingClientRect()
      if (menu && menu.top && menu.height) {
        navBar = (menu.top - statusBar) * 2 + menu.height
      }
    } catch (e) {
      // 取不到就退回 20 + 44，至少保证有值，不会塌成 0
    }
    return statusBar + navBar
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

  buildGreeting() {
    const h = new Date().getHours()
    if (h < 6) return '夜深了，注意休息'
    if (h < 11) return '早上好，今天也要好好吃'
    if (h < 14) return '中午好，记得按时吃饭'
    if (h < 18) return '下午好，别忘补水'
    return '晚上好，晚餐清淡一点'
  },

  loadAll() {
    const date = this.data.today
    return Promise.all([
      recordApi.summary(date),
      recordApi.list(date),
      sportApi.list(date),
      authApi.me().catch(() => null)
    ])
      .then(([summary, records, sports, user]) => {
        this.applyData(summary || {}, records || [], sports || [], user)
      })
      .catch(() => {
        // 请求层已经 toast 过，这里只保证 loading 结束，页面不会一直空白
        this.setData({ ready: true })
      })
  },

  applyData(summary, records, sports, user) {
    const goal = summary.goalIntake || 0
    const intake = summary.totalKcal || 0
    const burn = summary.exerciseKcal || 0
    const left = summary.netRemaining !== null && summary.netRemaining !== undefined
      ? summary.netRemaining
      : goal - intake + burn

    const mealTarget = summary.mealTarget || {}
    const meals = MEALS.map((code) => {
      const target = mealTarget[code] || 0
      const used = records
        .filter((r) => r.mealType === code)
        .reduce((sum, r) => sum + (r.totalKcal || 0), 0)
      return {
        code,
        label: fmt.mealLabel(code),
        intake: used,
        target,
        percent: target > 0 ? Math.min((used / target) * 100, 100) : 0,
        over: target > 0 && used > target
      }
    })

    const recent = records
      .slice()
      .sort((a, b) => (b.recordTime || '').localeCompare(a.recordTime || ''))
      .slice(0, 5)
      .map((r) => ({
        id: r.id,
        name: r.name,
        kcal: r.totalKcal,
        mealLabel: fmt.mealLabel(r.mealType),
        time: fmt.shortTime(r.recordTime),
        withItems: !!(r.items && r.items.length)
      }))

    this.setData({
      ready: true,
      intake,
      goal,
      burn,
      left,
      recordCount: records.length + sports.length,
      meals,
      exercises: sports.map((s) => ({
        id: s.id,
        name: s.sportName,
        minutes: s.durationMin,
        kcal: s.consumeKcal
      })),
      recent,
      user
    })

    if (user) getApp().globalData.user = user
  },

  goRecord() {
    wx.switchTab({ url: '/pages/record/index' })
  },

  goScan() {
    wx.navigateTo({ url: '/pages/scan/index' })
  },

  goTrend() {
    wx.switchTab({ url: '/pages/trend/index' })
  },

  goMatch() {
    wx.navigateTo({ url: '/pages/match/index' })
  },

  goBody() {
    wx.navigateTo({ url: '/pages/body/index' })
  },

  /** 首页点任意一条记录 → 交给记录页的编辑弹层（tab 页不能带 query，用 storage 传参） */
  onEditRecord(e) {
    const id = e.currentTarget.dataset.id
    wx.setStorageSync('pendingEditRecordId', id)
    wx.switchTab({ url: '/pages/record/index' })
  },

  onEditSport(e) {
    const id = e.currentTarget.dataset.id
    wx.setStorageSync('pendingEditSportId', id)
    wx.switchTab({ url: '/pages/record/index' })
  }
})
