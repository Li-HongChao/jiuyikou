/**
 * 运动。
 *
 * 消耗热量一律后端算（MET × 体重 × 时长），前端传 kcal 会被忽略；
 * met 与体重都存快照，改系数或掉秤都不会篡改历史记录。
 */
const { get, post, put, del } = require('../utils/request')

/** 运动库（预置 + 自定义） */
function lib() {
  return get('/sport/lib')
}

/** 某天运动记录（不传默认今天） */
function list(date) {
  return get('/sport', date ? { date } : {})
}

/**
 * 新增运动记录
 * @param {Object} payload {recordDate, recordTime, sportId, durationMin}
 *   自定义运动改传 {sportName, met, durationMin}
 */
function create(payload) {
  return post('/sport', payload)
}

function update(id, payload) {
  return put('/sport/' + id, payload)
}

function remove(id) {
  return del('/sport/' + id)
}

module.exports = { lib, list, create, update, remove }
