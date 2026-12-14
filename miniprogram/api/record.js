/**
 * 饮食记录。
 *
 * 字段口径以**后端实际实现**为准（不是 docs/API.md 的 v1.2 合同）：
 *   recordDate / recordTime / mealType / totalKcal / items[foodId,weightG]
 * 明细只传 foodId + weightG，热量由后端按食材库算，前端传 kcal 无效。
 */
const { get, post, put, del } = require('../utils/request')

/** 按日期查记录（不传默认今天），返回数组 */
function list(date) {
  return get('/record', date ? { date } : {})
}

/** 当日汇总：totalKcal / exerciseKcal / goalIntake / mealTarget / remaining / netRemaining / progress */
function summary(date) {
  return get('/record/summary', date ? { date } : {})
}

/**
 * 新增记录
 * @param {Object} payload {recordDate, recordTime, mealType, snackTag, name, imageUrl, items:[{foodId, weightG}]}
 */
function create(payload) {
  return post('/record', payload)
}

/** 编辑记录（整条替换明细，日期不可改） */
function update(id, payload) {
  return put('/record/' + id, payload)
}

/** 删除记录（后端逻辑删除） */
function remove(id) {
  return del('/record/' + id)
}

module.exports = { list, summary, create, update, remove }
