/**
 * 数据趋势。
 *
 * 后端没有 /trend 接口（v1.3 明确不做，前端本地合成），所以这里按天并发调
 * /record/summary?date=xxx 再自己拼。为保证不把浏览器连接池打满，按 5 个一批
 * 顺序发（7 天 2 批、30 天 6 批），实际耗时在本地环境是可接受的。
 */
const recordApi = require('../../api/record')
const authApi = require('../../api/auth')
const fmt = require('../../utils/format')
const { getToken } = require('../../utils/request')

const RANGES = [7, 30]
const BATCH = 5

Page({
  data: {
    range: 7,
    ranges: RANGES,
    days: [],
    goalIntake: 0,
    loading: false,
    stats: { avg: 0, onGoal: 0, over: 0, days: 0 }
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

  switchRange(e) {
    const range = Number(e.currentTarget.dataset.range)
    if (range === this.data.range) return
    this.setData({ range }, () => this.loadAll())
  },

  /** 生成最近 n 天的日期列表（升序，最后一天是今天） */
  buildDates(n) {
    const dates = []
    for (let i = n - 1; i >= 0; i--) dates.push(fmt.shiftDate(fmt.toDateStr(), -i))
    return dates
  },

  loadAll() {
    const dates = this.buildDates(this.data.range)
    this.setData({ loading: true })

    return authApi
      .me()
      .catch(() => ({}))
      .then((user) => {
        // 分批串行，批内并行
        const chunks = []
        for (let i = 0; i < dates.length; i += BATCH) chunks.push(dates.slice(i, i + BATCH))

        const results = []
        return chunks
          .reduce(
            (chain, chunk) =>
              chain.then(() =>
                Promise.all(chunk.map((d) => recordApi.summary(d).catch(() => ({})))).then((arr) => {
                  chunk.forEach((d, idx) => results.push({ date: d, summary: arr[idx] || {} }))
                })
              ),
            Promise.resolve()
          )
          .then(() => results)
          .then((rows) => {
            const days = rows.map((r) => {
              const s = r.summary || {}
              return {
                date: r.date,
                label: fmt.shortDate(r.date),
                totalKcal: s.totalKcal || 0,
                exerciseKcal: s.exerciseKcal || 0,
                goalIntake: s.goalIntake || 0,
                dayLabel: fmt.dateLabel(r.date)
              }
            })

            const goalIntake = days.reduce((acc, d) => acc || d.goalIntake, 0) || Number(user.goalIntake || 0)
            const active = days.filter((d) => d.totalKcal > 0)
            const avg = active.length
              ? Math.round(active.reduce((sum, d) => sum + d.totalKcal, 0) / active.length)
              : 0
            const onGoal = goalIntake ? active.filter((d) => d.totalKcal <= goalIntake).length : 0
            const over = goalIntake ? active.filter((d) => d.totalKcal > goalIntake).length : 0

            this.setData(
              {
                days,
                goalIntake,
                loading: false,
                stats: { avg, onGoal, over, days: active.length }
              },
              () => this.drawChart()
            )
          })
      })
      .catch(() => this.setData({ loading: false }))
  },

  /** 柱状图：每天一根柱，目标线横穿；超目标变橙 */
  drawChart() {
    const days = this.data.days
    const goal = this.data.goalIntake
    wx.createSelectorQuery()
      .in(this)
      .select('#trend')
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

        if (!days.length) return

        const padL = 34
        const padR = 10
        const padT = 12
        const padB = 22
        const innerW = width - padL - padR
        const innerH = height - padT - padB

        const maxVal = Math.max(goal * 1.2 || 0, Math.max.apply(null, days.map((d) => d.totalKcal)) || 0) || 1000

        const slot = innerW / days.length
        const barW = Math.max(3, Math.min(18, slot * 0.55))

        // 目标线
        if (goal) {
          const y = padT + innerH - (goal / maxVal) * innerH
          ctx.strokeStyle = '#16A34A'
          ctx.setLineDash([4, 4])
          ctx.lineWidth = 1
          ctx.beginPath()
          ctx.moveTo(padL, y)
          ctx.lineTo(width - padR, y)
          ctx.stroke()
          ctx.setLineDash([])
        }

        days.forEach((d, i) => {
          const x = padL + slot * i + (slot - barW) / 2
          const h = d.totalKcal ? Math.max(2, (d.totalKcal / maxVal) * innerH) : 0
          if (!h) return
          const y = padT + innerH - h
          ctx.fillStyle = goal && d.totalKcal > goal ? '#F59E0B' : '#16A34A'
          // 圆角柱：半径不超过柱宽一半
          const r = Math.min(barW / 2, 4)
          ctx.beginPath()
          ctx.moveTo(x, y + h)
          ctx.lineTo(x, y + r)
          ctx.quadraticCurveTo(x, y, x + r, y)
          ctx.lineTo(x + barW - r, y)
          ctx.quadraticCurveTo(x + barW, y, x + barW, y + r)
          ctx.lineTo(x + barW, y + h)
          ctx.closePath()
          ctx.fill()
        })

        // x 轴：只标首尾，30 天时中间会糊
        ctx.fillStyle = '#9CA3AF'
        ctx.font = '10px sans-serif'
        ctx.fillText('0', 12, padT + innerH - 10)
        ctx.textAlign = 'left'
        ctx.fillText(days[0].label, padL, height - 6)
        if (days.length > 1) {
          ctx.textAlign = 'right'
          ctx.fillText(days[days.length - 1].label, width - padR, height - 6)
        }
      })
  }
})
