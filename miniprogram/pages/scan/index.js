/**
 * 拍照识别。
 *
 * 流程：选图 → /ai/scan → 逐项确认 → 一次性提交为一条记录。
 *
 * 关于「未收录食材」的处理（这是本页存在的核心理由）：
 *   scan 返回的每一项都可能带 foodId（后端匹配到 t_food 就透传），带了的可以直接提交；
 *   为空的说明库里没有这个食物，**不能静默新建**——那会让用户库里堆出
 *   「鲜鸡胸肉 / 鸡胸肉 / 水煮鸡胸肉」三份同名数据。所以给三个明确出口：
 *   用相近食材（复用库里的 id）、新建个人食材（名字先剥前缀形容词）、忽略该项。
 */
const aiApi = require('../../api/ai')
const foodApi = require('../../api/food')
const recordApi = require('../../api/record')
const fmt = require('../../utils/format')
const { stripPrefix } = require('../../utils/normalize')
const { HOST } = require('../../config/env')
const { getToken } = require('../../utils/request')

Page({
  data: {
    meal: 'lunch',
    mealOptions: [
      { code: 'breakfast', label: '早餐' },
      { code: 'lunch', label: '午餐' },
      { code: 'dinner', label: '晚餐' },
      { code: 'snack', label: '加餐' }
    ],
    localImage: '',
    serverImage: '',

    scanning: false,
    scanned: false,
    error: '',
    tip: '',
    total: 0,
    verdict: null,
    verdictClass: '',
    items: [],
    unresolvedCount: 0,

    // 选相近食材
    picker: { show: false, index: -1, keyword: '', loading: false, list: [] },

    // 新建个人食材
    creator: { show: false, index: -1, foodName: '', kcalPer100g: '', saving: false },

    submitting: false
  },

  onLoad() {
    if (!getToken()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    const h = new Date().getHours()
    this.setData({ meal: h < 10 ? 'breakfast' : h < 15 ? 'lunch' : h < 17 ? 'snack' : 'dinner' })
  },

  onPickMeal(e) {
    this.setData({ meal: e.currentTarget.dataset.code })
  },

  // ==================== 选图 + 识别 ====================
  onChoose() {
    wx.chooseMedia({
      count: 1,
      mediaType: ['image'],
      sourceType: ['camera', 'album'],
      sizeType: ['compressed'],
      success: (res) => {
        const file = res.tempFiles[0]
        if (!file) return
        this.setData({ localImage: file.tempFilePath, error: '', scanned: false })
        this.doScan(file.tempFilePath)
      }
    })
  },

  doScan(filePath) {
    this.setData({ scanning: true, error: '' })
    aiApi
      .scan(filePath, { meal: this.data.meal })
      .then((res) => {
        const items = (res.items || []).map((it, idx) => ({
          ...it,
          idx,
          kept: true,
          source: it.foodId ? 'db' : 'ai'
        }))
        this.setData({
          scanning: false,
          scanned: true,
          tip: res.tip || '',
          total: res.total || 0,
          verdict: res.verdict || null,
          verdictClass: res.verdict ? 'v-' + res.verdict.level : '',
          serverImage: res.imageUrl ? (res.imageUrl.indexOf('http') === 0 ? res.imageUrl : HOST + res.imageUrl) : '',
          items
        })
        this.recount()
      })
      .catch((err) => {
        // 50300 = AI 不可用（没配 key / 模型超时），必须给能看懂的降级提示
        const isAiDown = err && err.code === 50300
        this.setData({
          scanning: false,
          error: isAiDown ? 'AI 暂时不可用，可改用「记录」页手动添加食材' : (err && err.msg) || '识别失败，请重试'
        })
      })
  },

  recount() {
    const unresolved = this.data.items.filter((i) => i.kept && !i.foodId).length
    this.setData({ unresolvedCount: unresolved })
  },

  onIgnore(e) {
    const idx = e.currentTarget.dataset.idx
    const items = this.data.items.map((i) => (i.idx === idx ? { ...i, kept: !i.kept } : i))
    this.setData({ items }, () => this.recount())
  },

  // ==================== 用相近食材 ====================
  onPickNearby(e) {
    const idx = e.currentTarget.dataset.idx
    const item = this.data.items.find((i) => i.idx === idx)
    this.setData({
      picker: { show: true, index: idx, keyword: stripPrefix(item.name), loading: true, list: [] }
    })
    this.searchFood(stripPrefix(item.name))
  },

  onPickerKeyword(e) {
    const keyword = e.detail.value
    this.setData({ 'picker.keyword': keyword })
    // 搜索节流：输入停下来 300ms 再打接口，避免每个字符一次请求
    clearTimeout(this._searchTimer)
    this._searchTimer = setTimeout(() => this.searchFood(keyword), 300)
  },

  searchFood(keyword) {
    this.setData({ 'picker.loading': true })
    foodApi
      .list({ keyword: keyword || '', page: 1, size: 30 })
      .then((page) => {
        this.setData({ 'picker.loading': false, 'picker.list': (page && page.records) || [] })
      })
      .catch(() => this.setData({ 'picker.loading': false, 'picker.list': [] }))
  },

  onChooseNearby(e) {
    const { id, name, kcal } = e.currentTarget.dataset
    const idx = this.data.picker.index
    const items = this.data.items.map((i) =>
      i.idx === idx ? { ...i, foodId: Number(id), source: 'picked', matchedName: name } : i
    )
    this.setData({ items, 'picker.show': false }, () => this.recount())
    wx.showToast({ title: '已匹配为「' + name + '」', icon: 'none' })
  },

  onClosePicker() {
    this.setData({ 'picker.show': false })
  },

  // ==================== 新建个人食材 ====================
  onCreate(e) {
    const idx = e.currentTarget.dataset.idx
    const item = this.data.items.find((i) => i.idx === idx)
    const grams = Number(item.grams) || 0
    // 反推每 100g 热量，clamp 到后端允许的 1-900
    let per100 = grams > 0 ? Math.round((Number(item.kcal) / grams) * 100) : 0
    if (!per100 || per100 < 1) per100 = 1
    if (per100 > 900) per100 = 900
    this.setData({
      creator: { show: true, index: idx, foodName: stripPrefix(item.name), kcalPer100g: per100, saving: false }
    })
  },

  onCreatorName(e) {
    this.setData({ 'creator.foodName': e.detail.value })
  },

  onCreatorKcal(e) {
    this.setData({ 'creator.kcalPer100g': e.detail.value })
  },

  onCreatorSave() {
    const c = this.data.creator
    const name = (c.foodName || '').trim()
    const per100 = Number(c.kcalPer100g)
    if (!name) {
      wx.showToast({ title: '请填食材名', icon: 'none' })
      return
    }
    if (!per100 || per100 < 1 || per100 > 900) {
      wx.showToast({ title: '每100g热量需 1-900', icon: 'none' })
      return
    }
    this.setData({ 'creator.saving': true })
    foodApi
      .createPersonal({ foodName: name, kcalPer100g: per100, displayUnit: '100g' })
      .then((food) => {
        const items = this.data.items.map((i) =>
          i.idx === c.index ? { ...i, foodId: food.id, source: 'created', matchedName: food.foodName } : i
        )
        this.setData({ items, 'creator.show': false, 'creator.saving': false }, () => this.recount())
        wx.showToast({ title: '已存入个人食材', icon: 'none' })
      })
      .catch(() => this.setData({ 'creator.saving': false }))
  },

  onCloseCreator() {
    this.setData({ 'creator.show': false })
  },

  // ==================== 提交 ====================
  onSubmit() {
    const kept = this.data.items.filter((i) => i.kept)
    if (!kept.length) {
      wx.showToast({ title: '没有可提交的食材', icon: 'none' })
      return
    }
    if (this.data.unresolvedCount > 0) {
      wx.showToast({ title: '还有 ' + this.data.unresolvedCount + ' 项未匹配', icon: 'none' })
      return
    }
    if (this.data.submitting) return

    const items = kept.map((i) => ({ foodId: i.foodId, weightG: Number(i.grams) || 1 }))
    // 记录名取热量最高的一项，方便列表里一眼看出吃了什么
    const main = kept.slice().sort((a, b) => (b.kcal || 0) - (a.kcal || 0))[0]

    this.setData({ submitting: true })
    recordApi
      .create({
        recordDate: fmt.toDateStr(),
        recordTime: fmt.nowTime(),
        mealType: this.data.meal,
        snackTag: this.data.meal === 'snack' ? 'snack' : undefined,
        name: main ? main.name : '拍照记录',
        imageUrl: this.data.serverImage ? this.data.serverImage.replace(HOST, '') : undefined,
        items
      })
      .then(() => {
        this.setData({ submitting: false })
        wx.showToast({ title: '已记入今日' })
        setTimeout(() => wx.switchTab({ url: '/pages/record/index' }), 600)
      })
      .catch(() => this.setData({ submitting: false }))
  },

  onReset() {
    this.setData({
      localImage: '',
      serverImage: '',
      scanned: false,
      error: '',
      items: [],
      total: 0,
      tip: '',
      verdict: null,
      unresolvedCount: 0
    })
  },

  goManual() {
    wx.switchTab({ url: '/pages/record/index' })
  },

  noop() {}
})
