/**
 * 日期与展示格式化。
 *
 * 日期一律用本地时区的 yyyy-MM-dd 字符串，与后端 LocalDate 对齐；
 * 不自己算跨天边界，账单/记录归属日以服务器返回的 date 为准。
 */

function pad(n) {
  return n < 10 ? '0' + n : '' + n
}

/** Date → 'yyyy-MM-dd' */
function toDateStr(date) {
  const d = date || new Date()
  return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate())
}

/** 'yyyy-MM-dd' → Date */
function parseDate(str) {
  if (!str) return new Date()
  const parts = str.split('-')
  return new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]))
}

/** 日期偏移，返回 'yyyy-MM-dd' */
function shiftDate(str, days) {
  const d = parseDate(str)
  d.setDate(d.getDate() + days)
  return toDateStr(d)
}

/** 'yyyy-MM-dd' → 'MM-DD'（趋势图 x 轴用） */
function shortDate(str) {
  if (!str) return ''
  const parts = str.split('-')
  return parts.length >= 3 ? parts[1] + '-' + parts[2] : str
}

/** 今天的中文描述：今天 / 昨天 / 10月20日 */
function dateLabel(str) {
  const today = toDateStr()
  if (str === today) return '今天'
  if (str === shiftDate(today, -1)) return '昨天'
  const d = parseDate(str)
  return d.getMonth() + 1 + '月' + d.getDate() + '日'
}

/** 'HH:mm:ss' → 'HH:mm' */
function shortTime(t) {
  if (!t) return ''
  return t.length >= 5 ? t.slice(0, 5) : t
}

/** 当前时间的 'HH:mm:ss'（后端 LocalTime 可直接解析） */
function nowTime() {
  const d = new Date()
  return pad(d.getHours()) + ':' + pad(d.getMinutes()) + ':' + pad(d.getSeconds())
}

const MEAL_LABEL = {
  breakfast: '早餐',
  lunch: '午餐',
  dinner: '晚餐',
  snack: '加餐'
}

const SNACK_LABEL = {
  snack: '零食',
  fruit: '水果',
  drink: '饮品'
}

function mealLabel(code) {
  return MEAL_LABEL[code] || '其他'
}

function snackLabel(code) {
  return SNACK_LABEL[code] || ''
}

/** 热量展示：整数，不加单位（单位由 UI 决定） */
function kcal(v) {
  const n = Number(v || 0)
  return Math.round(n)
}

/** 克重展示：整数 + g */
function grams(v) {
  return Math.round(Number(v || 0)) + 'g'
}

/** 体重展示：一位小数 + kg */
function weight(v) {
  const n = Number(v || 0)
  return (Math.round(n * 10) / 10).toFixed(1)
}

module.exports = {
  toDateStr,
  parseDate,
  shiftDate,
  shortDate,
  dateLabel,
  shortTime,
  nowTime,
  mealLabel,
  snackLabel,
  kcal,
  grams,
  weight,
  MEAL_LABEL,
  SNACK_LABEL
}
