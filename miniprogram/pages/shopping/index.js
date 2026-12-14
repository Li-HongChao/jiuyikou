/**
 * 购物清单。
 *
 * 纯采购职能：打勾只改 bought，不生成饮食记录（原型 v0.6 定稿口径）。
 * 删除是物理删除，所以二次确认。
 */
const shoppingApi = require('../../api/shopping')
const { getToken } = require('../../utils/request')

Page({
  data: {
    groups: [],
    pendingCount: 0,
    doneCount: 0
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
    return shoppingApi
      .list()
      .then((res) => {
        const groups = ((res && res.groups) || []).map((g) => {
          const items = (g.items || []).map((i) => ({ ...i, bought: !!i.bought }))
          const boughtCount = items.filter((i) => i.bought).length
          return { ...g, items, boughtCount, allBought: items.length > 0 && boughtCount === items.length }
        })
        let pendingCount = 0
        let doneCount = 0
        groups.forEach((g) => {
          g.items.forEach((i) => (i.bought ? doneCount++ : pendingCount++))
        })
        this.setData({ groups, pendingCount, doneCount })
      })
      .catch(() => {})
  },

  onToggleItem(e) {
    const { groupId, itemId, bought } = e.currentTarget.dataset
    const next = !bought
    // 乐观更新：打勾是高频操作，等接口回来再变会显得卡
    const groups = this.data.groups.map((g) => {
      if (String(g.id) !== String(groupId)) return g
      const items = g.items.map((i) => (String(i.id) === String(itemId) ? { ...i, bought: next } : i))
      const boughtCount = items.filter((i) => i.bought).length
      return { ...g, items, boughtCount, allBought: items.length > 0 && boughtCount === items.length }
    })
    this.setData({ groups })
    this.recount()

    shoppingApi.markItem(groupId, itemId, next).catch(() => {
      wx.showToast({ title: '同步失败，已回滚', icon: 'none' })
      this.loadAll()
    })
  },

  recount() {
    let pendingCount = 0
    let doneCount = 0
    this.data.groups.forEach((g) => {
      g.items.forEach((i) => (i.bought ? doneCount++ : pendingCount++))
    })
    this.setData({ pendingCount, doneCount })
  },

  onDeleteGroup(e) {
    const { id, name } = e.currentTarget.dataset
    wx.showModal({
      title: '删除清单',
      content: '「' + name + '」整组删除，不可恢复',
      confirmColor: '#EF4444',
      success: (res) => {
        if (!res.confirm) return
        shoppingApi
          .remove(id)
          .then(() => {
            wx.showToast({ title: '已删除', icon: 'none' })
            this.loadAll()
          })
          .catch(() => {})
      }
    })
  },

  goMatch() {
    wx.navigateTo({ url: '/pages/match/index' })
  }
})
