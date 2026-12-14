/**
 * 热量环（canvas 2d 绘制）。
 *
 * 为什么不用 conic-gradient：Skyline 渲染器对它的支持不稳定，
 * canvas 2d 在各端行为一致，且后面要加刻度也不用改结构。
 *
 * 中心文字用普通 view 叠在 canvas 上，不画在画布里——字体、行高、省略号交给 CSS 处理更省心。
 */
Component({
  properties: {
    /** 已摄入 kcal */
    intake: { type: Number, value: 0 },
    /** 目标 kcal */
    goal: { type: Number, value: 0 },
    /** 运动消耗 kcal */
    burn: { type: Number, value: 0 },
    /** 还可吃 kcal（= goal - intake + burn） */
    left: { type: Number, value: 0 }
  },

  data: {
    ratio: 0,
    over: false,
    leftText: '--'
  },

  observers: {
    'intake, goal, burn, left'(intake, goal, burn, left) {
      const over = goal > 0 && intake > goal
      this.setData({
        ratio: goal > 0 ? Math.min(intake / goal, 1) : 0,
        over,
        leftText: goal > 0 ? String(Math.round(goal - intake + burn)) : '--'
      })
      this.draw(goal > 0 ? Math.min(intake / goal, 1) : 0, over)
    }
  },

  lifetimes: {
    ready() {
      this.draw(this.data.ratio, this.data.over)
    }
  },

  methods: {
    draw(ratio, over) {
      const query = this.createSelectorQuery()
      query
        .select('#ring')
        .fields({ node: true, size: true })
        .exec((res) => {
          if (!res || !res[0] || !res[0].node) return
          const canvas = res[0].node
          const ctx = canvas.getContext('2d')

          const dpr = wx.getSystemInfoSync().pixelRatio || 2
          const size = res[0].width
          canvas.width = size * dpr
          canvas.height = size * dpr
          ctx.scale(dpr, dpr)
          ctx.clearRect(0, 0, size, size)

          const center = size / 2
          const lineWidth = size * 0.085
          const radius = center - lineWidth

          // 底环
          ctx.beginPath()
          ctx.arc(center, center, radius, 0, Math.PI * 2)
          ctx.strokeStyle = '#ECEDEE'
          ctx.lineWidth = lineWidth
          ctx.stroke()

          // 进度环：从 12 点方向顺时针
          if (ratio > 0) {
            const start = -Math.PI / 2
            ctx.beginPath()
            ctx.arc(center, center, radius, start, start + Math.PI * 2 * ratio)
            ctx.strokeStyle = over ? '#EF4444' : '#16A34A'
            ctx.lineWidth = lineWidth
            ctx.lineCap = 'round'
            ctx.stroke()
          }
        })
    }
  }
})
