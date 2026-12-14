/**
 * 食材名归一化。
 *
 * 只做一件事：剥掉前面的烹饪/状态形容词（鲜、生、熟、煎、炸、烤、水煮、自制、低脂、无糖…），
 * 因为后端的 bestMatch 是「双向包含 + 长度差最小」，带前缀的写法能命中，但用户手建时
 * 如果把「鲜鸡胸肉」原样存进去，同一个东西就会以两个名字躺在库里。
 *
 * 故意不剥名词后缀（丝/片/丁/丸/块）：
 *   鸡胸肉丝 ≈ 鸡胸肉（只是切法），但鸡肉丸 ≠ 鸡胸肉（配料和热量都不一样）。
 *   后缀决定的是「另一个食物」，不是「同一个食物的另一种写法」。
 */

const PREFIXES = [
  '鲜', '新鲜', '生', '熟', '冷冻', '速冻', '即食',
  '煎', '炸', '烤', '蒸', '煮', '水煮', '清蒸', '红烧', '爆炒', '炒', '卤', '炖', '焖',
  '自制', '手作', '现做', '家常',
  '低脂', '无糖', '脱脂', '低卡', '零卡', '少油', '无盐', '低盐'
]

/**
 * 剥前缀。按长度倒序匹配，避免「水煮」被「煮」先吃掉一半。
 * @param {String} name 原始名
 * @returns {String} 归一化名（剥完为空则原样返回）
 */
function stripPrefix(name) {
  let s = String(name || '').trim()
  if (!s) return s
  const sorted = PREFIXES.slice().sort((a, b) => b.length - a.length)
  let changed = true
  // 循环剥：「新鲜水煮鸡胸肉」需要剥两次；限制轮数防止意外死循环
  let guard = 0
  while (changed && guard < 4) {
    changed = false
    for (let i = 0; i < sorted.length; i++) {
      const p = sorted[i]
      // 剩 2 个字以内就不再剥，否则「熟食」会被剥成「食」
      if (s.length - p.length >= 2 && s.indexOf(p) === 0) {
        s = s.slice(p.length)
        changed = true
        guard++
        break
      }
    }
  }
  return s || String(name).trim()
}

module.exports = { stripPrefix }
