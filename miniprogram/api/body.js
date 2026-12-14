/**
 * 体重。
 *
 * 打卡不只插快照，后端会同步 t_user.weight 并重算 TDEE（目标摄入不动）。
 */
const { get, post } = require('../utils/request')

/** 体重折线数据，range 只认 7/30/90（其他值按 7 处理） */
function list(range) {
  return get('/body', { range: range || 7 })
}

/** 记录今天体重（一天一条，重复提交覆盖） */
function save(weight) {
  return post('/body', { weight })
}

module.exports = { list, save }
