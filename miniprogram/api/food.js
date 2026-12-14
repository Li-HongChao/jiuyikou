/**
 * 食材库。
 *
 * 列表接口返回 PageResult：{records, total, size, current, pages}
 * 不缓存全量（后端口径是服务端分页 + 旁路缓存），记录页按需搜索。
 */
const { get, post, put, del } = require('../utils/request')

/**
 * 分页查询食材
 * @param {Object} q {category, keyword, page, size}
 */
function list(q) {
  const data = {}
  if (q) {
    if (q.category) data.category = q.category
    if (q.keyword) data.keyword = q.keyword
    data.page = q.page || 1
    data.size = q.size || 20
  }
  return get('/food/list', data)
}

function detail(id) {
  return get('/food/' + id)
}

/** 新增个人食材（同用户同名幂等，返回已有那条） */
function createPersonal(payload) {
  return post('/food/personal', payload)
}

/** 我的个人食材 */
function myList() {
  return get('/food/my')
}

function update(id, payload) {
  return put('/food/' + id, payload)
}

function remove(id) {
  return del('/food/' + id)
}

module.exports = { list, detail, createPersonal, myList, update, remove }
