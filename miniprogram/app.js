/**
 * 全局入口。
 *
 * 冷启动只做两件事：
 *   1. 把 env 里的环境信息挂到 globalData，方便调试面板查看；
 *   2. 读一次本地登录态，让首页不必等异步再判断（真正的守卫在页面 onShow，冷启动可能拿不到 storage）。
 */
const ENV = require('./config/env')

App({
  globalData: {
    baseUrl: ENV.BASE_URL,
    /** 状态栏高度（px）：首页是自定义导航，内容要自己让开这一截 */
    statusBarHeight: 20,
    /** 用户档案缓存：多个页面都要用（首页算还可吃、记录页算分餐目标） */
    user: null,
    /** 食物库缓存：记录页选食材、识别结果匹配都要用，避免每次进页面重拉 */
    foodCache: null
  },

  onLaunch() {
    // 清理上一版的临时标记，避免升级后残留脏数据
    wx.removeStorageSync('needBindPhone')

    // 首页用 navigationStyle:custom 全屏自绘，标题会顶到时间/电量那一行下面，
    // 所以在启动时量一次状态栏高度，页面拿去做顶部补偿。
    const info = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync()
    this.globalData.statusBarHeight = info.statusBarHeight || 20
  }
})
