/**
 * 体重打卡。
 *
 * 打卡会同步 t_user.weight 并让后端重算 TDEE —— 所以这里不是"记一行日志"，
 * 而是会改档案的动作，按钮上直接写清后果。
 * 折线用 canvas 2d 自己画（同 kcal-ring 的理由：不依赖 conic-gradient / 图表库）。
 */
const bodyApi = require('../../api/body')
const authApi = require('../../api/auth')
const fmt = require('../../utils/format')
const { getToken } = require('../../utils/request')

const RANGES = [7, 30, 90]

Page({
  data: {
    range: 7,
    ranges: RANGES,
    weight: '',
    todayLogged: false,
    list: [],
    user: {},
    stats: { latest: '—', delta: '', min: '—', max: '—' }
  },

  onLoad() {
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
    return Promise.all([bodyApi.list(this.data.range), authApi.me().catch(() => ({}))])
      .then(([log, user]) => {
        const list = ((log && log.list) || []).map((p) => ({
          date: p.date,
          weight: Number(p.weight),
          label: fmt.shortDate(p.date)
        }))
        const today = fmt.toDateStr()
        const todayLogged = list.some((p) => p.date === today)

        const weights = list.map((p) => p.weight)
        const latest = weights.length ? weights[weights.length - 1] : Number(user.weight || 0)
        const first = weights.length ? weights[0] : latest
        const delta = weights.length > 1 ? (latest - first).toFixed(1) : ''
        const min = weights.length ? Math.min.apply(null, weights) : '—'
        const max = weights.length ? Math.max.apply(null, weights) : '—'

        this.setData(
          {
            list,
            user: user || {},
            todayLogged,
            stats: {
              latest: latest || '—',
              delta,
              min,
              max
            },
            weight: this.data.weight || (latest ? String(latest) : '')
          },
          () => this.drawChart()
        )
      })
      .catch(() => {})
  },

  switchRange(e) {
    const range = Number(e.currentTarget.dataset.range)
    if (range === this.data.range) return
    this.setData({ range }, () => this.loadAll())
  },

  onWeightInput(e) {
    this.setData({ weight: e.detail.value })
  },

  onStep(e) {
    const step = Number(e.currentTarget.dataset.step)
    let v = Number(this.data.weight || 0) + step
    // 体重保留一位小数，避免 61.700000001 这种浮点噪音
    v = Math.round(v * 10) / 10
    if (v < 30) v = 30
    if (v > 300) v = 300
    this.setData({ weight: String(v) })
  },

  onSave() {
    const w = Number(this.data.weight)
    if (!w || w < 30 || w > 300) {
      wx.showToast({ title: '体重需在 30-300kg', icon: 'none' })
      return
    }
    bodyApi
      .save(w)
      .then(() => {
        wx.showToast({ title: '已打卡', icon: 'none' })
        this.setData({ weight: String(w) })
        this.loadAll()
      })
      .catch(() => {})
  },

  /** 折线图：canvas 2d，按容器实际像素画，dpr 自适应 */
  drawChart() {
    const list = this.data.list
    const query = wx.createSelectorQuery().in(this)
    query
      .select('#chart')
      .fields({ node: true, size: true })
      .exec((res) => {
        if (!res || !res[0] || !res[0].node) return
        const canvas = res[0].node
        const width = res[0].width
        const height = res[0].height
        const dpr = wx.getSystemInfoSync().pixelRatio || 2

        canvas.width = width * dpr
        canvas.height = height * dpr
        const ctx = canvas.getContext('2d')
        ctx.scale(dpr, dpr)
        ctx.clearRect(0, 0, width, height)

        if (!list.length) {
          ctx.fillStyle = '#9CA3AF'
          ctx.font = '12px sans-serif'
          ctx.textAlign = 'center'
          ctx.fillText('还没有体重数据，先打一次卡', width / 2, height / 2)
          return
        }

        const padL = 34
        const padR = 12
        const padT = 14
        const padB = 24
        const innerW = width - padL - padR
        const innerH = height - padT - padB

        const weights = list.map((p) => p.weight)
        let min = Math.min.apply(null, weights)
        let max = Math.max.apply(null, weights)
        // 只有一个点或全部相同时，人为撑开上下界，否则线会贴在边上
        if (max - min < 1) {
          min -= 1
          max += 1
        }
        const xOf = (i) => padL + (list.length === 1 ? innerW / 2 : (innerW * i) / (list.length - 1))
        const yOf = (w) => padT + innerH - ((w - min) / (max - min)) * innerH

        // 横向参考线 + 刻度
        ctx.strokeStyle = '#ECEDEE'
        ctx.lineWidth = 1
        ctx.fillStyle = '#9CA3AF'
        ctx.font = '10px sans-serif'
        ctx.textAlign = 'right'
        for (let i = 0; i <= 2; i++) {
          const y = padT + (innerH * i) / 2
          ctx.beginPath()
          ctx.moveTo(padL, y)
          ctx.lineTo(width - padR, y)
          ctx.stroke()
          const v = max - ((max - min) * i) / 2
          ctx.fillText(v.toFixed(1), padL - 6, y + 3)
        }

        // 折线
        ctx.strokeStyle = '#16A34A'
        ctx.lineWidth = 2
        ctx.lineJoin = 'round'
        ctx.beginPath()
        list.forEach((p, i) => {
          const x = xOf(i)
          const y = yOf(p.weight)
          if (i === 0) ctx.moveTo(x, y)
          else ctx.lineTo(x, y)
        })
        ctx.stroke()

        // 面积填充（轻微渐变，视觉上不空）
        if (list.length > 1) {
          const grad = ctx.createLinearGradient(0, padT, 0, padT + innerH)
          grad.addColorStop(0, 'rgba(22,163,74,0.18)')
          grad.addColorStop(1, 'rgba(22,163,74,0.01)')
          ctx.fillStyle = grad
          ctx.beginPath()
          ctx.moveTo(xOf(0), yOf(list[0].weight))
          list.forEach((p, i) => ctx.lineTo(xOf(i), yOf(p.weight)))
          ctx.lineTo(xOf(list.length - 1), padT + innerH)
          ctx.lineTo(xOf(0), padT + innerH)
          ctx.closePath()
          ctx.fill()
        }

        // 数据点：点多时只画最后一个，避免糊成一片
        const showDots = list.length <= 12
        list.forEach((p, i) => {
          if (!showDots && i !== list.length - 1) return
          ctx.beginPath()
          ctx.arc(xOf(i), yOf(p.weight), 3, 0, Math.PI * 2)
          ctx.fillStyle = '#16A34A'
          ctx.fill()
          ctx.strokeStyle = '#fff'
          ctx.lineWidth = 1.5
          ctx.stroke()
        })

        // x 轴首尾日期
        ctx.fillStyle = '#9CA3AF'
        ctx.font = '10px sans-serif'
        ctx.textAlign = 'left'
        ctx.fillText(list[0].label, padL, height - 6)
        if (list.length > 1) {
          ctx.textAlign = 'right'
          ctx.fillText(list[list.length - 1].label, width - padR, height - 6)
        }
      })
  }
})
