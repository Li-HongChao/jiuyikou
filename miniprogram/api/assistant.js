/**
 * 场景提示词（渐进增强）。
 *
 * 后端用规则拼文案，由用户档案的 mode 驱动语气（宽松/标准/严格）。
 * 定位是增强展示：拿不到就隐藏插槽，**绝不能阻塞页面主流程**。
 */
const { get } = require('../utils/request')

/**
 * 取场景提示词
 * @param {Array<String>} scenes home / record / scan / body / trend / match / shopping / profile
 */
function prompts(scenes) {
  const list = (scenes || []).slice(0, 6).join(',')
  return get('/assistant/prompts', { scenes: list }, { silent: true })
}

module.exports = { prompts }
