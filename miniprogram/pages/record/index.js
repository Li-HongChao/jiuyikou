/**
 * 记录页（饮食 / 运动）。
 *
 * 与原型的一处轻微简化：原型里「搜索 → 加入选择集 → 点开份量弹层」是两步选材，
 * 这里改成「点食物直接开份量弹层」，弹层内保持不关闭、可连续录入并用同组 chip 切换食物，
 * 录入流畅度和连续录入的体验一致，但少了一层选择集状态，减少误触。
 *
 * 铁律：提交只传 foodId + weightG，热量一律后端算（前端算的 kcal 会被覆盖）。
 */
const recordApi = require('../../api/record')
const foodApi = require('../../api/food')
const sportApi = require('../../api/sport')
const aiApi = require('../../api/ai')
const fmt = require('../../utils/format')
const { getToken } = require('../../utils/request')

const CATEGORY_NAME = { staple: '主食', protein: '蛋白质', vegetable: '蔬菜水果', other: '其他' }
const GRAM_PRESETS = [50, 100, 150, 200, 300]
const MEAL_ORDER = ['breakfast', 'lunch', 'dinner', 'snack']

/** 按当前时间猜餐次，省用户一次点击 */
function guessMeal() {
  const h = new Date().getHours()
  if (h < 10) return 'breakfast'
  if (h < 15) return 'lunch'
  if (h < 17) return 'snack'
  return 'dinner'
}

Page({
  data: {
    tab: 'meal',
    today: '',

    // 饮食
    keyword: '',
    groups: [],
    filteredGroups: [],
    records: [],
    summary: {},

    // 运动
    sportLib: [],
    sports: [],

    gramPresets: GRAM_PRESETS,
    mealOptions: [
      { code: 'breakfast', label: '早餐' },
      { code: 'lunch', label: '午餐' },
      { code: 'dinner', label: '晚餐' },
      { code: 'snack', label: '加餐' }
    ],
    snackOptions: [
      { code: 'snack', label: '零食' },
      { code: 'fruit', label: '水果' },
      { code: 'drink', label: '饮品' }
    ],

    // 份量弹层
    sheet: {
      show: false,
      food: null,
      grams: 100,
      meal: 'lunch',
      snackTag: '',
      sameGroup: [],
      addedCount: 0,
      saving: false
    },

    // 记录编辑弹层
    editor: {
      show: false,
      id: null,
      name: '',
      meal: 'lunch',
      snackTag: '',
      items: [],
      saving: false
    },

    // 运动弹层
    sportSheet: {
      show: false,
      mode: 'add',
      id: null,
      sport: null,
      minutes: 30,
      saving: false
    },

    // 录入模式：food = 按食材单条记；dish = 整道菜一键带入
    pickMode: 'food',
    dishKeyword: '',
    dishResults: [],
    dishLoading: false,

    // 菜品明细弹层（选中菜品后先给用户看清单再入库）
    dishSheet: {
      show: false,
      dish: null,
      meal: 'lunch',
      items: [],
      replacing: -1,
      pickKeyword: '',
      saving: false
    }
  },

  onLoad() {
    this.setData({ today: fmt.toDateStr(), 'sheet.meal': guessMeal() })
  },

  onShow() {
    if (!getToken()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    this.loadAll().then(() => this.consumePendingEdit())
  },

  onPullDownRefresh() {
    this.loadAll().then(() => wx.stopPullDownRefresh())
  },

  /** 首页点记录/运动进来时，用 storage 传 id（tab 页不能带 query） */
  consumePendingEdit() {
    const recordId = wx.getStorageSync('pendingEditRecordId')
    if (recordId) {
      wx.removeStorageSync('pendingEditRecordId')
      const target = (this.data.records || []).find((r) => String(r.id) === String(recordId))
      if (target) this.openEditor(target)
      return
    }
    const sportId = wx.getStorageSync('pendingEditSportId')
    if (sportId) {
      wx.removeStorageSync('pendingEditSportId')
      const target = (this.data.sports || []).find((s) => String(s.id) === String(sportId))
      if (target) this.openSportEditor(target)
    }
  },

  loadAll() {
    const date = this.data.today
    return Promise.all([
      recordApi.list(date),
      recordApi.summary(date),
      sportApi.list(date),
      this.data.sportLib.length ? Promise.resolve(this.data.sportLib) : sportApi.lib(),
      this.data.groups.length ? Promise.resolve(null) : foodApi.list({ page: 1, size: 100 })
    ])
      .then(([records, summary, sports, sportLib, foodPage]) => {
        const patch = {
          records: records || [],
          summary: summary || {},
          sports: (sports || []).map((s) => ({
            ...s,
            label: s.sportName + ' · ' + s.durationMin + ' 分钟',
            timeText: fmt.shortTime(s.recordTime)
          })),
          sportLib: sportLib || []
        }
        if (foodPage) {
          const groups = this.buildGroups((foodPage && foodPage.records) || [])
          patch.groups = groups
          patch.filteredGroups = groups
        }
        this.setData(patch)
      })
      .catch(() => {})
  },

  /** 按分类分组，顺序固定：主食 → 蛋白质 → 蔬菜水果 → 其他 */
  buildGroups(foods) {
    const map = {}
    foods.forEach((f) => {
      const code = f.category || 'other'
      if (!map[code]) map[code] = []
      map[code].push(f)
    })
    const order = ['staple', 'protein', 'vegetable', 'other']
    return order
      .filter((code) => map[code] && map[code].length)
      .map((code) => ({
        code,
        name: CATEGORY_NAME[code] || code,
        items: map[code]
      }))
  },

  // ==================== 顶部 tab ====================
  switchTab(e) {
    this.setData({ tab: e.currentTarget.dataset.tab })
  },

  // ==================== 搜索 ====================
  onSearch(e) {
    const keyword = (e.detail.value || '').trim()
    this.setData({ keyword })
    this.applySearch(keyword)
  },

  onClearSearch() {
    this.setData({ keyword: '' })
    this.applySearch('')
  },

  applySearch(keyword) {
    if (!keyword) {
      this.setData({ filteredGroups: this.data.groups })
      return
    }
    const kw = keyword.toLowerCase()
    const filtered = this.data.groups
      .map((g) => ({
        ...g,
        items: g.items.filter((i) => (i.foodName || '').toLowerCase().indexOf(kw) >= 0)
      }))
      .filter((g) => g.items.length)
    this.setData({ filteredGroups: filtered })
  },

  // ==================== 份量弹层 ====================
  onPickFood(e) {
    const { groupIndex, itemIndex } = e.currentTarget.dataset
    const group = this.data.filteredGroups[groupIndex]
    if (!group) return
    const food = group.items[itemIndex]
    if (!food) return
    this.openSheet(food, group)
  },

  openSheet(food, group) {
    const meal = this.data.sheet.meal || guessMeal()
    this.setData({
      sheet: {
        show: true,
        food,
        grams: 100,
        meal,
        snackTag: meal === 'snack' ? this.data.sheet.snackTag || 'snack' : '',
        sameGroup: (group && group.items) || [],
        addedCount: this.data.sheet.addedCount || 0,
        saving: false
      }
    })
  },

  /** 弹层内同组食物横向切换：换食物但保留份量 */
  onSwitchFood(e) {
    const id = e.currentTarget.dataset.id
    const target = (this.data.sheet.sameGroup || []).find((f) => String(f.id) === String(id))
    if (!target) return
    this.setData({ 'sheet.food': target })
  },

  onPickMeal(e) {
    const meal = e.currentTarget.dataset.code
    this.setData({
      'sheet.meal': meal,
      'sheet.snackTag': meal === 'snack' ? this.data.sheet.snackTag || 'snack' : ''
    })
  },

  onPickSnack(e) {
    this.setData({ 'sheet.snackTag': e.currentTarget.dataset.code })
  },

  onPickGram(e) {
    this.setData({ 'sheet.grams': Number(e.currentTarget.dataset.gram) })
  },

  onGramInput(e) {
    const v = Number(e.detail.value)
    this.setData({ 'sheet.grams': isNaN(v) ? '' : v })
  },

  onGramStep(e) {
    const step = Number(e.currentTarget.dataset.step)
    let next = Number(this.data.sheet.grams || 0) + step
    if (next < 1) next = 1
    if (next > 5000) next = 5000
    this.setData({ 'sheet.grams': next })
  },

  /** 确认添加：创建一条记录，弹层不关闭，可继续录入 */
  onConfirmAdd() {
    const s = this.data.sheet
    const grams = Number(s.grams)
    if (!grams || grams < 1) {
      wx.showToast({ title: '请输入份量', icon: 'none' })
      return
    }
    if (s.saving) return
    this.setData({ 'sheet.saving': true })

    recordApi
      .create({
        recordDate: this.data.today,
        recordTime: fmt.nowTime(),
        mealType: s.meal,
        snackTag: s.meal === 'snack' ? s.snackTag || 'snack' : undefined,
        name: s.food.foodName,
        items: [{ foodId: s.food.id, weightG: grams }]
      })
      .then(() => {
        this.setData({
          'sheet.saving': false,
          'sheet.addedCount': (s.addedCount || 0) + 1
        })
        wx.showToast({ title: '已添加', icon: 'none' })
        this.loadAll()
      })
      .catch(() => this.setData({ 'sheet.saving': false }))
  },

  onCloseSheet() {
    this.setData({ sheet: { ...this.data.sheet, show: false, addedCount: 0 } })
  },

  /** 完成：关弹层并回首页看结果（原型行为） */
  onFinishRecord() {
    this.setData({ sheet: { ...this.data.sheet, show: false, addedCount: 0 } })
    this.loadAll().then(() => wx.switchTab({ url: '/pages/index/index' }))
  },

  // ==================== 记录编辑 ====================
  onTapRecord(e) {
    const id = e.currentTarget.dataset.id
    const target = this.data.records.find((r) => String(r.id) === String(id))
    if (target) this.openEditor(target)
  },

  openEditor(record) {
    this.setData({
      editor: {
        show: true,
        id: record.id,
        name: record.name,
        meal: record.mealType,
        snackTag: record.snackTag || '',
        items: (record.items || []).map((i) => ({
          foodId: i.foodId,
          foodName: i.foodName,
          weightG: i.weightG,
          kcal: i.kcal
        })),
        saving: false
      }
    })
  },

  onEditorPickMeal(e) {
    const meal = e.currentTarget.dataset.code
    this.setData({
      'editor.meal': meal,
      'editor.snackTag': meal === 'snack' ? this.data.editor.snackTag || 'snack' : ''
    })
  },

  onEditorWeightInput(e) {
    const index = Number(e.currentTarget.dataset.index)
    const v = Number(e.detail.value)
    this.setData({ ['editor.items[' + index + '].weightG']: isNaN(v) ? '' : v })
  },

  onEditorRemoveItem(e) {
    const index = Number(e.currentTarget.dataset.index)
    const items = this.data.editor.items.slice()
    items.splice(index, 1)
    if (!items.length) {
      wx.showToast({ title: '至少保留一项食材', icon: 'none' })
      return
    }
    this.setData({ 'editor.items': items })
  },

  onEditorSave() {
    const ed = this.data.editor
    const items = ed.items
      .map((i) => ({ foodId: i.foodId, weightG: Number(i.weightG) }))
      .filter((i) => i.foodId && i.weightG >= 1)
    if (!items.length) {
      wx.showToast({ title: '明细不合法', icon: 'none' })
      return
    }
    this.setData({ 'editor.saving': true })
    recordApi
      .update(ed.id, {
        mealType: ed.meal,
        snackTag: ed.meal === 'snack' ? ed.snackTag || 'snack' : undefined,
        name: ed.name,
        items
      })
      .then(() => {
        this.setData({ 'editor.show': false, 'editor.saving': false })
        wx.showToast({ title: '已保存', icon: 'none' })
        this.loadAll()
      })
      .catch(() => this.setData({ 'editor.saving': false }))
  },

  onEditorDelete() {
    const id = this.data.editor.id
    wx.showModal({
      title: '删除这条记录？',
      content: '删除后热量统计会同步变化',
      confirmColor: '#EF4444',
      success: (res) => {
        if (!res.confirm) return
        recordApi.remove(id).then(() => {
          this.setData({ 'editor.show': false })
          wx.showToast({ title: '已删除', icon: 'none' })
          this.loadAll()
        })
      }
    })
  },

  onCloseEditor() {
    this.setData({ 'editor.show': false })
  },

  // ==================== 运动 ====================
  onPickSport(e) {
    const id = e.currentTarget.dataset.id
    const sport = this.data.sportLib.find((s) => String(s.id) === String(id))
    if (!sport) return
    this.setData({
      sportSheet: { show: true, mode: 'add', id: null, sport, minutes: 30, saving: false }
    })
  },

  onTapSport(e) {
    const id = e.currentTarget.dataset.id
    const target = this.data.sports.find((s) => String(s.id) === String(id))
    if (!target) return
    this.openSportEditor(target)
  },

  openSportEditor(record) {
    const sport = this.data.sportLib.find((s) => String(s.id) === String(record.sportId)) || {
      id: record.sportId,
      sportName: record.sportName,
      met: record.met
    }
    this.setData({
      sportSheet: {
        show: true,
        mode: 'edit',
        id: record.id,
        sport,
        minutes: record.durationMin,
        saving: false
      }
    })
  },

  onSportMinutesInput(e) {
    const v = Number(e.detail.value)
    this.setData({ 'sportSheet.minutes': isNaN(v) ? '' : v })
  },

  onSportStep(e) {
    const step = Number(e.currentTarget.dataset.step)
    let next = Number(this.data.sportSheet.minutes || 0) + step
    if (next < 1) next = 1
    if (next > 600) next = 600
    this.setData({ 'sportSheet.minutes': next })
  },

  /** 编辑模式下换项目 */
  onSportSwitch(e) {
    if (this.data.sportSheet.mode !== 'edit') return
    const id = e.currentTarget.dataset.id
    const sport = this.data.sportLib.find((s) => String(s.id) === String(id))
    if (!sport) return
    this.setData({ 'sportSheet.sport': sport })
  },

  onSportSave() {
    const s = this.data.sportSheet
    const minutes = Number(s.minutes)
    if (!minutes || minutes < 1) {
      wx.showToast({ title: '请输入时长', icon: 'none' })
      return
    }
    if (s.saving) return
    this.setData({ 'sportSheet.saving': true })

    const payload = { sportId: s.sport.id, durationMin: minutes }
    const action = s.mode === 'edit'
      ? sportApi.update(s.id, payload)
      : sportApi.create({ recordDate: this.data.today, recordTime: fmt.nowTime(), ...payload })

    action
      .then(() => {
        this.setData({ 'sportSheet.show': false, 'sportSheet.saving': false })
        wx.showToast({ title: s.mode === 'edit' ? '已保存' : '已记录', icon: 'none' })
        this.loadAll()
      })
      .catch(() => this.setData({ 'sportSheet.saving': false }))
  },

  onSportDelete() {
    const id = this.data.sportSheet.id
    wx.showModal({
      title: '删除这条运动？',
      confirmColor: '#EF4444',
      success: (res) => {
        if (!res.confirm) return
        sportApi.remove(id).then(() => {
          this.setData({ 'sportSheet.show': false })
          wx.showToast({ title: '已删除', icon: 'none' })
          this.loadAll()
        })
      }
    })
  },

  onCloseSportSheet() {
    this.setData({ 'sportSheet.show': false })
  },

  // ==================== 按菜品记 ====================
  switchPickMode(e) {
    const mode = e.currentTarget.dataset.mode
    if (!mode || mode === this.data.pickMode) return
    this.setData({ pickMode: mode, keyword: '', dishKeyword: '', dishResults: [] })
    if (mode === 'food') this.applySearch('')
  },

  onDishInput(e) {
    const kw = (e.detail.value || '').trim()
    this.setData({ dishKeyword: kw })
    if (this._dishTimer) clearTimeout(this._dishTimer)
    if (!kw) {
      this.setData({ dishResults: [] })
      return
    }
    // 手打菜名逐字请求太费，停 350ms 再查
    this._dishTimer = setTimeout(() => this.searchDish(kw), 350)
  },

  onDishClear() {
    if (this._dishTimer) clearTimeout(this._dishTimer)
    this.setData({ dishKeyword: '', dishResults: [] })
  },

  searchDish(kw) {
    this.setData({ dishLoading: true })
    aiApi
      .matchByDish(kw)
      .then((res) => {
        this.setData({
          dishLoading: false,
          dishResults: (res && res.dishes) || []
        })
      })
      .catch(() => this.setData({ dishLoading: false, dishResults: [] }))
  },

  /** 点菜品 → 先弹明细，确认后才入库 */
  onPickDish(e) {
    const id = e.currentTarget.dataset.id
    const dish = (this.data.dishResults || []).find((d) => String(d.id) === String(id))
    if (!dish) return
    const meal = this.data.sheet.meal || guessMeal()
    this.setData({
      dishSheet: {
        show: true,
        dish,
        meal,
        items: (dish.items || []).map((it) => ({
          name: it.name,
          grams: it.grams,
          kcal: it.kcal,
          foodId: it.foodId || null,
          estKcal: it.estKcal,
          unitDesc: it.unitDesc,
          kcalStatus: it.kcalStatus || (it.foodId ? 'db' : 'est')
        })),
        replacing: -1,
        pickKeyword: '',
        saving: false
      }
    })
  },

  onDishWeightInput(e) {
    const i = Number(e.currentTarget.dataset.index)
    const v = Number(e.detail.value)
    const items = this.data.dishSheet.items.slice()
    items[i] = Object.assign({}, items[i], { grams: isNaN(v) ? '' : v })
    this.setData({ 'dishSheet.items': items })
  },

  onDishPickMeal(e) {
    this.setData({ 'dishSheet.meal': e.currentTarget.dataset.code })
  },

  /** 未知食材：打开替换面板，从食材库挑一个顶上（第一期只做一次性替换，不记忆） */
  onDishReplace(e) {
    this.setData({
      'dishSheet.replacing': Number(e.currentTarget.dataset.index),
      'dishSheet.pickKeyword': ''
    })
  },

  onDishPickInput(e) {
    this.setData({ 'dishSheet.pickKeyword': (e.detail.value || '').trim() })
  },

  onDishPickFood(e) {
    const id = e.currentTarget.dataset.id
    const i = this.data.dishSheet.replacing
    if (i < 0) return
    let target = null
    const groups = this.data.groups || []
    for (let g = 0; g < groups.length && !target; g++) {
      target = groups[g].items.find((x) => String(x.id) === String(id))
    }
    if (!target) return
    const items = this.data.dishSheet.items.slice()
    items[i] = Object.assign({}, items[i], {
      foodId: target.id,
      name: target.foodName,
      // 展示用预估值，最终热量仍由后端按库重算
      kcal: Math.round(((target.kcalPer100g || 0) * Number(items[i].grams || 0)) / 100),
      estKcal: null,
      kcalStatus: 'db',
      unitDesc: null
    })
    this.setData({ 'dishSheet.items': items, 'dishSheet.replacing': -1 })
  },

  onDishCloseReplace() {
    this.setData({ 'dishSheet.replacing': -1 })
  },

  onDishConfirm() {
    const s = this.data.dishSheet
    if (s.saving) return
    const items = []
    s.items.forEach((it, idx) => {
      const w = Number(it.grams)
      if (!w || w < 1) return
      if (it.foodId) {
        items.push({ foodId: it.foodId, weightG: w, sortOrder: idx })
      } else {
        items.push({ foodName: it.name, estKcal: Number(it.estKcal || 0), weightG: w, sortOrder: idx })
      }
    })
    if (!items.length) {
      wx.showToast({ title: '明细不合法', icon: 'none' })
      return
    }
    this.setData({ 'dishSheet.saving': true })
    recordApi
      .create({
        recordDate: this.data.today,
        recordTime: fmt.nowTime(),
        mealType: s.meal,
        snackTag: s.meal === 'snack' ? 'snack' : undefined,
        name: s.dish.name,
        items
      })
      .then(() => {
        this.setData({ 'dishSheet.show': false, 'dishSheet.saving': false })
        wx.showToast({ title: '已记入', icon: 'none' })
        this.loadAll()
      })
      .catch(() => this.setData({ 'dishSheet.saving': false }))
  },

  onDishClose() {
    this.setData({ 'dishSheet.show': false })
  },

  goShopping() {
    wx.navigateTo({ url: '/pages/shopping/index' })
  },

  /** 弹层内容区的空处理器：只为拦住 catchtap，避免点内容也触发遮罩关闭 */
  noop() {}
})
