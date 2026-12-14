/**
 * 设置。
 *
 * 三块：档案编辑（PUT /user/profile，传什么改什么）、目标重算、个人食材管理。
 * 提醒类开关后端还没接口，只落本地 storage，UI 上明确标注「本地偏好」，
 * 不做成看起来能推送的假开关。
 */
const authApi = require('../../api/auth')
const foodApi = require('../../api/food')
const { getToken } = require('../../utils/request')

const ACTIVITY = [
  { code: 'sedentary', label: '久坐', desc: '几乎不运动' },
  { code: 'light', label: '轻度', desc: '每周 1-3 次' },
  { code: 'moderate', label: '中度', desc: '每周 3-5 次' },
  { code: 'high', label: '高强度', desc: '每周 6-7 次' }
]
const MODES = [
  { code: 'relaxed', label: '宽松' },
  { code: 'standard', label: '标准' },
  { code: 'strict', label: '严格' }
]
const LOCAL_SWITCH_KEY = 'local_switches'

Page({
  data: {
    form: { nickname: '', gender: 0, birthDate: '', height: '', targetWeight: '' },
    activity: 'sedentary',
    mode: 'standard',
    origin: null,

    activityOptions: ACTIVITY,
    modeOptions: MODES,
    genderOptions: [
      { code: 0, label: '保密' },
      { code: 1, label: '男' },
      { code: 2, label: '女' }
    ],

    myFoods: [],
    showFoods: false,

    switches: { dailyRemind: true, fasting: true, weeklyReport: false },
    recalculating: false,
    saving: false
  },

  onLoad() {
    if (!getToken()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    const saved = wx.getStorageSync(LOCAL_SWITCH_KEY)
    if (saved) this.setData({ switches: { ...this.data.switches, ...saved } })
    this.loadProfile()
    this.loadFoods()
  },

  loadProfile() {
    authApi.me().then((user) => {
      const form = {
        nickname: user.nickname || '',
        gender: user.gender == null ? 0 : user.gender,
        birthDate: user.birthDate || '',
        height: user.height || '',
        targetWeight: user.targetWeight || ''
      }
      this.setData({
        form,
        activity: user.activityLevel || 'sedentary',
        mode: user.mode || 'standard',
        origin: { ...form, activity: user.activityLevel || 'sedentary', mode: user.mode || 'standard' }
      })
    })
  },

  loadFoods() {
    foodApi
      .myList()
      .then((list) => this.setData({ myFoods: list || [] }))
      .catch(() => {})
  },

  onInput(e) {
    const field = e.currentTarget.dataset.field
    this.setData({ ['form.' + field]: e.detail.value })
  },

  onPickGender(e) {
    this.setData({ 'form.gender': Number(e.currentTarget.dataset.code) })
  },

  onPickActivity(e) {
    this.setData({ activity: e.currentTarget.dataset.code })
  },

  onPickMode(e) {
    this.setData({ mode: e.currentTarget.dataset.code })
  },

  onPickDate(e) {
    this.setData({ 'form.birthDate': e.detail.value })
  },

  onToggleSwitch(e) {
    const key = e.currentTarget.dataset.key
    const switches = { ...this.data.switches, [key]: !this.data.switches[key] }
    this.setData({ switches })
    wx.setStorageSync(LOCAL_SWITCH_KEY, switches)
  },

  /** 只提交改动过的字段，避免把没改的字段（尤其体重）覆盖回去 */
  onSave() {
    const { form, activity, mode, origin } = this.data
    const payload = {}
    if (form.nickname !== origin.nickname) payload.nickname = (form.nickname || '').trim()
    if (Number(form.gender) !== Number(origin.gender)) payload.gender = Number(form.gender)
    if (form.birthDate !== origin.birthDate) payload.birthDate = form.birthDate
    if (String(form.height) !== String(origin.height)) payload.height = Number(form.height)
    if (String(form.targetWeight) !== String(origin.targetWeight)) payload.targetWeight = Number(form.targetWeight)
    if (activity !== origin.activity) payload.activityLevel = activity
    if (mode !== origin.mode) payload.mode = mode

    if (!Object.keys(payload).length) {
      wx.showToast({ title: '没有改动', icon: 'none' })
      return
    }
    if (payload.height !== undefined && !(payload.height >= 120 && payload.height <= 250)) {
      wx.showToast({ title: '身高需 120-250cm', icon: 'none' })
      return
    }
    if (payload.targetWeight !== undefined && !(payload.targetWeight >= 30 && payload.targetWeight <= 300)) {
      wx.showToast({ title: '目标体重需 30-300kg', icon: 'none' })
      return
    }

    this.setData({ saving: true })
    authApi
      .updateProfile(payload)
      .then(() => {
        this.setData({ saving: false })
        wx.showToast({ title: '已保存', icon: 'none' })
        this.loadProfile()
      })
      .catch(() => this.setData({ saving: false }))
  },

  onRecalc() {
    if (this.data.recalculating) return
    this.setData({ recalculating: true })
    authApi
      .recalcGoal()
      .then((res) => {
        this.setData({ recalculating: false })
        const goal = res && res.goalIntake ? res.goalIntake : ''
        wx.showToast({ title: goal ? '新目标 ' + goal + ' kcal' : '已重算', icon: 'none' })
        this.loadProfile()
      })
      .catch(() => this.setData({ recalculating: false }))
  },

  onToggleFoods() {
    this.setData({ showFoods: !this.data.showFoods })
  },

  onDeleteFood(e) {
    const id = e.currentTarget.dataset.id
    const name = e.currentTarget.dataset.name
    wx.showModal({
      title: '删除个人食材',
      content: '「' + name + '」删除后不可恢复',
      confirmColor: '#EF4444',
      success: (res) => {
        if (!res.confirm) return
        foodApi
          .remove(id)
          .then(() => {
            wx.showToast({ title: '已删除', icon: 'none' })
            this.loadFoods()
          })
          .catch(() => {})
      }
    })
  }
})
