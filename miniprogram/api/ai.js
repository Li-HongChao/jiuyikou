/**
 * AI 能力。
 *
 * 关键事实（决定前端怎么写）：
 *   1. scan 与 chat 依赖大模型，超时/未配 key 统一返回 50300，**必须能降级**；
 *   2. match-by-food / match-by-dish 是数据库规则检索，没配 key 也能用；
 *   3. scan / match-by-dish 返回的每个食材项都带 foodId（后端已透传），
 *      kcalSource=db 的项可直接提交记录；foodId 为空说明库里真没有，需要用户确认后再落库。
 */
const { post, upload } = require('../utils/request')

/**
 * 拍照识别（multipart，字段名 file）
 * @param {String} filePath 本地临时文件路径
 * @param {Object} extra {meal, note}
 */
function scan(filePath, extra) {
  const form = {}
  if (extra) {
    if (extra.meal) form.meal = extra.meal
    if (extra.note) form.note = extra.note
  }
  return upload('/ai/scan', filePath, form)
}

/** 由菜寻餐：手头食材 → 推荐菜谱 */
function matchByFood(foods, meal) {
  return post('/ai/match-by-food', { foods, meal: meal || 'lunch' })
}

/** 由餐寻菜：菜名 → 食材清单 */
function matchByDish(keyword) {
  return post('/ai/match-by-dish', { keyword })
}

/** AI 问答（带当日上下文） */
function chat(message, history, withContext) {
  return post('/ai/chat', {
    message,
    history: history || [],
    withContext: withContext !== false
  })
}

module.exports = { scan, matchByFood, matchByDish, chat }
