/**
 * AI 搭配。
 *
 * 两个方向，都走数据库规则检索（不依赖大模型，没配 key 也能用）：
 *   由菜寻餐 match-by-dish：菜名 → 食材清单（带 foodId、克重、热量）→ 可整菜入清单 / 直接记账
 *   由食材找菜 match-by-food：手头食材 → 菜谱（命中哪些、还缺哪些）
 *
 * 由食材找菜给的菜谱没有克重明细，所以那边只做「看」，不提供加入清单。
 */
const aiApi = require('../../api/ai')
const shoppingApi = require('../../api/shopping')
const recordApi = require('../../api/record')
const fmt = require('../../utils/format')
const { getToken } = require('../../utils/request')

Page({
  data: {
    tab: 'dish',
    meal: 'lunch',
    mealOptions: [
      { code: 'breakfast', label: '早餐' },
      { code: 'lunch', label: '午餐' },
      { code: 'dinner', label: '晚餐' }
    ],

    // 由菜寻餐
    keyword: '',
    searching: false,
    dishes: [],

    // 由食材找菜
    foodInput: '',
    handFoods: [],
    quickFoods: ['鸡胸肉', '鸡蛋', '西兰花', '黄瓜', '番茄', '米饭'],
    matching: false,
    recipes: [],
    matchError: ''
  },

  onLoad() {
    if (!getToken()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    const h = new Date().getHours()
    this.setData({ meal: h < 10 ? 'breakfast' : h < 15 ? 'lunch' : 'dinner' })
  },

  switchTab(e) {
    this.setData({ tab: e.currentTarget.dataset.tab })
  },

  onPickMeal(e) {
    this.setData({ meal: e.currentTarget.dataset.code })
  },

  // ==================== 由菜寻餐 ====================
  onKeyword(e) {
    this.setData({ keyword: e.detail.value })
  },

  onSearch() {
    const keyword = (this.data.keyword || '').trim()
    if (!keyword) {
      wx.showToast({ title: '输入菜名，如 番茄炒蛋', icon: 'none' })
      return
    }
    if (this.data.searching) return
    this.setData({ searching: true })
    aiApi
      .matchByDish(keyword)
      .then((res) => {
        const dishes = ((res && res.dishes) || []).map((d) => {
          const items = d.items || []
          return {
            ...d,
            items,
            // 有 foodId 的项才能直接提交记录，这里先算好标记
            readyCount: items.filter((i) => i.foodId).length,
            allReady: items.length > 0 && items.every((i) => i.foodId)
          }
        })
        this.setData({ dishes, searching: false })
      })
      .catch(() => this.setData({ searching: false, dishes: [] }))
  },

  /** 整菜加入购物清单（采购职能，不生成饮食记录） */
  onAddShopping(e) {
    const id = e.currentTarget.dataset.id
    const dish = this.data.dishes.find((d) => String(d.id) === String(id))
    if (!dish) return
    shoppingApi
      .add({
        name: dish.name,
        items: (dish.items || []).map((i) => ({ name: i.name, grams: i.grams, kcal: i.kcal }))
      })
      .then(() => wx.showToast({ title: '已加入清单', icon: 'none' }))
      .catch(() => {})
  },

  /** 整菜记入今日饮食：只提交库内已有 foodId 的项 */
  onAddRecord(e) {
    const id = e.currentTarget.dataset.id
    const dish = this.data.dishes.find((d) => String(d.id) === String(id))
    if (!dish) return
    if (!dish.allReady) {
      wx.showToast({ title: '有食材未入库，去「识别」页逐项确认', icon: 'none' })
      return
    }
    recordApi
      .create({
        recordDate: fmt.toDateStr(),
        recordTime: fmt.nowTime(),
        mealType: this.data.meal,
        name: dish.name,
        items: dish.items.map((i) => ({ foodId: i.foodId, weightG: i.grams }))
      })
      .then(() => {
        wx.showToast({ title: '已记入今日' })
        setTimeout(() => wx.switchTab({ url: '/pages/index/index' }), 600)
      })
      .catch(() => {})
  },

  // ==================== 由食材找菜 ====================
  onFoodInput(e) {
    this.setData({ foodInput: e.detail.value })
  },

  onAddFood() {
    const v = (this.data.foodInput || '').trim()
    if (!v) return
    if (this.data.handFoods.indexOf(v) >= 0) {
      this.setData({ foodInput: '' })
      return
    }
    if (this.data.handFoods.length >= 20) {
      wx.showToast({ title: '最多 20 种', icon: 'none' })
      return
    }
    this.setData({ handFoods: this.data.handFoods.concat([v]), foodInput: '' })
  },

  onQuickFood(e) {
    const name = e.currentTarget.dataset.name
    if (this.data.handFoods.indexOf(name) >= 0) return
    this.setData({ handFoods: this.data.handFoods.concat([name]) })
  },

  onRemoveFood(e) {
    const name = e.currentTarget.dataset.name
    this.setData({ handFoods: this.data.handFoods.filter((f) => f !== name) })
  },

  onMatch() {
    if (!this.data.handFoods.length) {
      wx.showToast({ title: '先加几样手头食材', icon: 'none' })
      return
    }
    if (this.data.matching) return
    this.setData({ matching: true, matchError: '' })
    aiApi
      .matchByFood(this.data.handFoods, this.data.meal)
      .then((res) => {
        this.setData({ matching: false, recipes: (res && res.recipes) || [] })
      })
      .catch((err) => {
        this.setData({
          matching: false,
          recipes: [],
          matchError: (err && err.msg) || '搭配失败，请重试'
        })
      })
  },

  /** 把这道菜缺的食材一次性加进清单 */
  onAddMissing(e) {
    const name = e.currentTarget.dataset.name
    const recipe = this.data.recipes.find((r) => r.name === name)
    if (!recipe || !(recipe.missing || []).length) return
    shoppingApi
      .add({
        name: recipe.name,
        // 缺的食材只有名字，没有克重和热量；清单允许 0，采购看的是名字
        items: recipe.missing.map((m) => ({ name: m, grams: 0, kcal: 0 }))
      })
      .then(() => wx.showToast({ title: '缺的 ' + recipe.missing.length + ' 样已入清单', icon: 'none' }))
      .catch(() => {})
  }
})
