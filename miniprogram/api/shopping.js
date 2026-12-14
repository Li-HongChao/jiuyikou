/**
 * 购物清单（纯采购职能，与饮食记录彻底解耦）。
 *
 * 买菜打勾不会生成饮食记录，删记录也不会动清单——这是原型 v0.6 定稿的口径。
 */
const { get, post, put, del } = require('../utils/request')

/** 清单分组列表（后端外层包了 {groups:[...]}） */
function list() {
  return get('/shopping')
}

/**
 * 整菜加入清单
 * @param {Object} payload {name, items:[{name, grams, kcal}]}
 */
function add(payload) {
  return post('/shopping', payload)
}

/** 勾选已买 / 取消已买 */
function markItem(groupId, itemId, bought) {
  return put('/shopping/' + groupId + '/items/' + itemId, { bought })
}

/** 删除整条清单（物理删除） */
function remove(groupId) {
  return del('/shopping/' + groupId)
}

module.exports = { list, add, markItem, remove }
