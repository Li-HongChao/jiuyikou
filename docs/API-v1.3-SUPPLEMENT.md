# API v1.3 补充说明（体重 / 运动 / 购物 / 提示词 / AI）

> 分支：`feature/api-v1.3`　基线：`Dev`（`4c5d350`）
> 编译状态：`mvn -o compile` 通过（JDK 17 / Maven 3.9.9）
> 本文分两部分：**第一部分**是本版本补了什么、怎么设计的；**第二部分**是涉及中间件与三方工具的功能点拆解 + 可直接背诵的面试话术稿。

---

## 第一部分 · 本版本补充内容

### 1. 背景

v1.2 的 13 个接口只覆盖了「登录 / 档案 / 食材 / 记录」，前端要跑通 10 个页面还差 16 个接口。本版本按「不破坏既有契约、只增不改」的原则一次补齐，前端只需把 `src/config/env.js` 里的 MOCK 开关逐个关掉即可切到真实接口。

### 2. 新增接口清单

| # | 方法 | 路径 | 说明 |
|---|------|------|------|
| 1 | GET | `/api/v1/body?range=7` | 体重折线数据，`range` 只认 7/30/90，其他值按 7 处理 |
| 2 | POST | `/api/v1/body` | 记录体重，一天一条，重复提交即覆盖当日快照 |
| 3 | GET | `/api/v1/sport/lib` | 运动库（预置 + 用户自定义） |
| 4 | GET | `/api/v1/sport?date=` | 某天运动记录 |
| 5 | POST | `/api/v1/sport` | 新增运动记录，服务端算消耗 |
| 6 | PUT | `/api/v1/sport/{id}` | 修改运动记录 |
| 7 | DELETE | `/api/v1/sport/{id}` | 删除运动记录（逻辑删除） |
| 8 | POST | `/api/v1/auth/logout` | 退出登录 |
| 9 | GET | `/api/v1/shopping` | 购物清单（按加入日期倒序） |
| 10 | POST | `/api/v1/shopping` | 整菜加入清单 |
| 11 | PUT | `/api/v1/shopping/{id}/items/{itemId}` | 勾选已买 / 取消已买 |
| 12 | DELETE | `/api/v1/shopping/{id}` | 删除整条清单 |
| 13 | GET | `/api/v1/assistant/prompts?scenes=` | 场景提示词（`scenes` 逗号分隔，最多 6 个） |
| 14 | POST | `/api/v1/ai/scan` | 拍照识别（multipart，字段名 `file`） |
| 15 | POST | `/api/v1/ai/match-by-food` | 手头食材 → 菜谱 |
| 16 | POST | `/api/v1/ai/match-by-dish` | 菜名 → 食材清单 |
| 17 | POST | `/api/v1/user/recalc-goal` | 按当前档案显式重算目标摄入（TDEE−500，下限 1200） |

改造 1 个：

- `GET /api/v1/food/list` 增加可选参数 `keyword`，超过 32 字符返回 `40000`。

### 3. 字段与契约变更

- `RecordSummaryVO` 新增 `mealTarget`：`{breakfast, lunch, dinner, snack}`，四项之和**恒等于** `goalIntake`。
  - 基准是 1800 kcal 下的 500/700/600/300，按用户实际目标等比缩放；四舍五入的误差补到 `lunch`，避免出现「四项加起来差 1 kcal」的尴尬。
  - `exerciseKcal` 从写死的 `0` 改成真实汇总（`t_sport_record.consume_kcal` 当日求和）。
- 购物清单响应外层包一层 `{groups:[...]}`，与前端 mock 的 `ShoppingListVO` 对齐。
- AI 搭配响应分别是 `{recipes:[...]}`、`{dishes:[...]}`，同样对齐前端。
- 时间口径统一：`date` 参数缺省即今天，查询区间为 `今天 - (days-1) ~ 今天`（含今天）。

### 4. 关键设计决定

**4.1 体重打卡要顺手更新档案**

`POST /body` 不只是插一条快照，还会同步 `t_user.weight` 并重算 TDEE。否则用户连续一周打卡，首页显示的目标摄入却还是旧体重算出来的，数据自相矛盾。
`goalIntake` 处理得很克制：**只在为空时补默认值**，用户手动改过的目标绝不覆盖——这是用户资产，不能被系统「顺手优化」掉。

**4.2 运动消耗公式与快照**

`消耗(kcal) = MET × 体重(kg) × 时长(h)`。`met` 和 `weight_snapshot` 都存快照，不存外键引用：运动库后续改系数、用户后续掉秤，历史记录都必须保持当时的数值，否则昨天的消耗量今天会自己变。
没有体重直接抛 `BAD_REQUEST`「请先在档案中填写体重」，而不是拿一个默认 60kg 硬算——宁可让用户补数据，也别给假数字。

**4.3 购物清单与饮食记录彻底解耦**

买菜打勾不会生成饮食记录，饮食记录也不会自动进清单。听着像废话，但这是很多同类产品的坑：一旦耦合，用户删掉一条记录，购物清单里的东西跟着消失，非常反直觉。所以清单是纯采购职能，`t_shopping_group` 也没有 `is_deleted`，删除是物理删除（先删明细再删组头）。

**4.4 提示词是「规则版」，不是模型版**

`/assistant/prompts` 内部用规则拼文案，由用户档案的 `mode`（relaxed / standard / strict）驱动语气：
- relaxed：偏鼓励，「还有 480 kcal 的空间，不用太紧张」
- standard：量化，「目标 1800，已用 1320，剩余 480」
- strict：紧盯缺口，「仅剩 480 kcal，晚餐请控制在 480 kcal 以内」

为什么不直接上大模型：这个功能的定位是**渐进增强**，页面缺了它照样能用；规则版是确定性的，同样数据永远同样建议；接口形状已按最终形态（`{scenes:{...}}`）定好，以后把内部换成模型调用，前端一行不用改。

**4.5 AI 三接口：只有一个真的需要模型**

- `scan`（拍照识别）：必须多模态模型，规则做不到把像素翻译成食材。
- `match-by-food` / `match-by-dish`：本质是食材名的集合匹配，用 `t_dish` / `t_dish_item` 检索反而更稳、更便宜、结果可复现，所以做成**规则检索**。

由此带来一个很实际的好处：**没配 `AI_API_KEY` 的环境，两个搭配功能照样能用**，只有拍照识别返回 `50300`。这比「三个接口全挂」体面得多。

搭配打分：命中数多 > 缺得少 > 热量低，三个维度依次比较，取前 5 条。

**4.6 模型输出一律不可信**

`scan` 的返回值做了三层防御：剥 markdown 代码块 → 只抠第一个 `{` 到最后一个 `}` → 逐项 clamp（`grams` 0~3000、`kcal` 0~5000、最多 8 项）。`total` 由**服务端自己求和**，不用模型给的数字。
模型超时 / key 无效 / 网络不通，统一转 `AI_UNAVAILABLE(50300)`，内部异常不外泄。

### 5. 已知未做（下一版本）

- `t_ai_call_log` / `t_ai_quota` 的调用记账与配额限流尚未接入，目前 AI 调用只有日志。
- `GET /trend` 仍未实现，前端 `MOCK.trend` 还是 `true`。
- `/home/overview` 不做，前端本地合成。
- `scan` 的 `meal` 参数已接收但暂未参与 prompt，等真实 key 联调时再按餐次给不同提示。

---

## 第二部分 · 中间件与三方工具：功能点 + 面试话术稿

### 6. 功能点速查

| 组件 | 在本项目里干什么 | 关键实现点 |
|------|------------------|------------|
| MySQL 唯一索引 | 保证「一天一条体重快照」 | `t_user_body_snapshot` 建 `uk_user_date(user_id, snapshot_date)`，重复打卡走「先查后改」，唯一索引兜底并发插入 |
| MyBatis-Plus | 单表 CRUD 与条件查询 | `LambdaQueryWrapper` 免写列名、编译期就能发现字段写错；`orderByAsc` + `.last("LIMIT 200")` 做保护性截断 |
| MyBatis-Plus 逻辑删除 | 运动记录删除 | `t_sport_record.is_deleted`，删了还能追溯，与物理删除的购物清单形成对照 |
| Redis | 食材详情缓存、列表缓存 | key 里带 `keyword` 段（空则 `-`）、`like` 前转义 `\ % _`；逻辑过期用 `CacheValue.expireAt` 标记「逻辑上过期但物理还在」 |
| Sa-Token | 登录态 | `Authorization: Bearer <token>`，白名单只放登录/验证码/公开食材查询，其余 `/api/v1/**` 默认拦截；`logout()` 清 token |
| Spring AI | 拍照识别 | `ChatClient` + `media(MimeType, Resource)` 多模态入参；`ObjectProvider` 注入，没配模型时不影响启动 |
| Flyway | 表结构与种子数据 | V1 建 14 张表、V2 灌 6 道菜、V3 加手机号登录、V4 加个人食材 |

### 7. 三分钟口述稿

> 这段可以直接照着念，语速正常约 2 分 40 秒。

**【开场：一句话定位】**
「就一口」是一个减脂饮食管理后端，Spring Boot 3 + MyBatis-Plus + MySQL + Redis，做了微信/手机号登录、食材库、饮食记录、体重趋势、运动消耗、购物清单和 AI 拍照识别。v1.3 这一版主要补的是「让前端十个页面都能跑通真实接口」。

**【主线一：缓存，重点讲一致性】**
食材详情是典型读多写少，我加了缓存，但缓存最难的不是加，是**不一致**。我用了两套方案分工：
普通商品详情用「Cache Aside + 互斥锁重建」——读不到就抢锁回源，抢不到就短暂自旋等一下，保证同一时刻只有一个线程打 DB，避免缓存击穿把数据库打挂。
但互斥锁的代价是**请求会阻塞**。所以对于可能变成热点的 key，我准备了逻辑过期方案：缓存里存一个 `expireAt`，物理 key 不过期，读到 `expireAt` 已过就先返回旧值、再丢一个任务到线程池异步重建。**用「短暂读旧值」换「请求不阻塞」**。
这里有个容易被追问的点：逻辑过期看着也像加锁，区别在于**锁的粒度从请求线程转到了重建任务**，请求线程永远不等。另外异步重建期间 key 一直存在，前端看到的是「旧的但完整」的数据，不会出现空窗期。

**【主线二：为什么要分类用两套缓存】**
不是所有 key 都值得上逻辑过期。分页列表的 key 维度是「分类×页码×每页条数」，每一页只有少量请求访问，属于伪热点；对它们上逻辑过期，结果是一大堆分页结果常驻内存、内存被打爆，收益是负的。所以我只对单一热点 key 用逻辑过期，列表老老实实用互斥锁。**技术选型要看数据形态，不是看哪个方案更新**。

**【主线三：AI 的降级设计】**
AI 这块我做了个取舍：三个接口里只有拍照识别真的需要多模态模型，另外两个「由菜寻餐」「由餐寻菜」本质是食材名的集合匹配，我用数据库检索实现。好处是**没配 API key 的环境两个搭配功能照样能用**，只有拍照识别返回 50300。
模型输出我一律不信：先剥 markdown 代码块、只抠 JSON 主体、对克重和热量逐项 clamp，`total` 由服务端自己求和。模型超时或 key 失效统一转业务错误码 50300，内部异常不外泄。AI 是增强功能，不能让它成为主链路的单点故障。

**【收尾：一个具体的技术细节】**
举个小例子：体重打卡我不只插入快照，还会同步更新用户档案里的体重并重算 TDEE，否则用户连打一周卡，首页的目标摄入还是旧体重算的，数据自相矛盾。但 `goalIntake` 我只在为空时补默认值，用户手动改过的绝不覆盖——那是用户资产。

### 8. 追问预案

| 面试官可能问 | 怎么答 |
|---|---|
| 逻辑过期怎么保证不重复重建？ | 「谁抢到重建标记谁去建，用 Redis 的 `SETNX` 或本地 `ConcurrentHashMap` 的 `putIfAbsent` 做标记，重建完再清标记。标记本身带短 TTL，防止重建线程挂了把 key 永久锁死。」 |
| 异步重建期间用户读到旧数据，能接受吗？ | 「能，而且必须接受。这是逻辑过期的设计前提——用一致性换可用性。业务上食材热量这种数据变化频率很低，读到几分钟前的旧值没有影响；如果是库存、余额这种强一致场景，就不该用逻辑过期。」 |
| 缓存和数据库不一致怎么兜底？ | 「写操作先更库再删缓存，不更新缓存（更新缓存会有并发写覆盖问题）。删失败就重试 + 记日志补偿，极端场景靠缓存 TTL 兜底最终一致。」 |
| 一天一条体重，并发重复提交怎么防？ | 「`uk_user_date` 唯一索引兜底，先按 `user_id + date` 查，有就更新、没有就插入；如果并发插入撞了唯一键，捕获 `DuplicateKeyException` 转成更新。」 |
| 为什么运动记录存 MET 和体重快照，不存外键？ | 「历史数据不能被后来的修改污染。运动库改了系数、用户掉了秤，昨天的消耗量必须还是昨天算出来的那个数，所以存快照。」 |
| MyBatis-Plus 逻辑删除和物理删除怎么选？ | 「看数据有没有追溯价值。运动记录、饮食记录要能查历史、可能涉及数据统计，用逻辑删除；购物清单是一次性采购工具，删了就该真的没了，物理删除更省心，也不用到处过滤 `is_deleted`。」 |
| 为什么 AI 只在一个接口用模型？ | 「成本、确定性、可测性三点。规则检索结果可复现、可写单测、零 token 成本；模型适合做规则表达不了的事，比如把像素翻译成食材。**能用确定性代码解决的，别交给概率模型。**」 |
| 模型返回的 JSON 解析失败怎么办？ | 「先做格式清洗，剥代码块、抠首尾大括号；还解析不了就抛 50300 让前端降级到手动输入。绝不让一次模型抽风影响用户记账。」 |
| 提示词为什么不用大模型生成？ | 「这个功能定位是渐进增强，页面缺了照样能用。规则版确定性强、零成本，而且接口形状按最终形态定好了，以后内部换成模型调用前端不用改。」 |

### 9. 复现命令

```powershell
$env:JAVA_HOME='D:\tool\JDK17'
Set-Location 'E:\Project\diet-ai-backend'
& 'D:\tool\apache-maven-3.9.9\bin\mvn.cmd' -q -o compile
```

启动后 Swagger：`http://localhost:8080/swagger-ui/index.html`
测试账号：手机 `13800000001`，dev 验证码 `123456`。

若要联调 `scan`，需先配真实 key（豆包 Ark / DeepSeek 均兼容 OpenAI 协议）：

```yaml
spring:
  ai:
    openai:
      api-key: ${AI_API_KEY}
      base-url: https://ark.cn-beijing.volces.com/api/v3
      chat:
        options:
          model: <你的接入点 ID>
```

---

## 10. 联调实测记录（2026-12-11）

启动方式（离线依赖已缓存，不再走 `spring-boot:run`，避免它去拉 test 依赖）：

```powershell
mvn -o compile
mvn dependency:build-classpath -Dmdep.outputFile=target\cp.txt -Dmdep.includeScope=runtime
java -cp "target\classes;$(Get-Content target\cp.txt -Raw)" com.jiuyikou.JiuyikouApplication
```

实测结果（账号 `13800000001`，档案体重先打卡为 82.0kg）：

| 接口 | 结果 |
|---|---|
| `POST /body` 82.4 → 再提交 82.0 | 同日覆盖成功，`GET /body?range=7` 只剩一条 82.0 |
| `GET /body?range=99` | 非法值按 7 处理，返回 `range: 7` |
| `GET /record/summary` | `mealTarget = {438, 613, 525, 263}`，和 = 1839 = `goalIntake` |
| `POST /sport` 跑步 30min | `consumeKcal = 328`（8.0 × 82 × 0.5），`summary.exerciseKcal` 同步变 328、`netRemaining` 1839→2167 |
| `PUT /sport/{id}` 改 60min | `consumeKcal = 656`，MET 沿用快照 |
| `DELETE /sport/{id}` | 列表变空（逻辑删除） |
| `POST /shopping` 宫保鸡丁 | 明细落库；同名再提交 → `40900 已在购物清单中` |
| `PUT /shopping/{id}/items/{itemId}` | `bought` 由 false → true，列表可见 |
| `GET /assistant/prompts?scenes=home,record,trend,body` | 4 条文案按 mode 生成，`trend` 因数据不足走「数据太少」文案 |
| `POST /ai/match-by-dish` keyword=鸡 | 命中 3 道菜，带完整食材明细与 `desc` |
| `POST /ai/match-by-food` 鸡胸肉+黄瓜 | 宫保鸡丁（命中 2、缺 2）排第一，鸡胸肉沙拉次之 |
| `POST /ai/match-by-food` 空数组 | `40000 请至少提供一个手头食材` |
| `POST /ai/scan` 不带文件 | `40000 请上传图片` |
| `POST /ai/scan` 传 jpg（占位 key） | `50300 AI 识别暂时不可用，请稍后重试`（降级生效，未抛 500） |
| `POST /ai/scan` 传 txt | `40000 只支持图片文件` |
| `GET /food/list?keyword=鸡` | 命中 1 条，缓存 key 带 keyword 段正常 |
| `GET /food/list?keyword=` 超 32 字符 | `40000 keyword 不能超过 32 个字符` |
| `POST /auth/logout` → `GET /auth/me` | 登出后 `40100 未登录` |

### 联调暴露并已修复的两个 bug

1. **分餐目标被误差修正吃掉**（`RecordServiceImpl`）
   基准表是 500/700/600/300（合计 2100），但 `BASE_MEAL_TOTAL` 硬编码成 1800，缩放系数偏大，取整后总和 2146，多出来的 307 全被「补到 lunch」的逻辑减掉——实测 `goalIntake=1839` 时午餐只剩 **408**，而晚餐是 613，明显不合理。
   修复：`BASE_MEAL_TOTAL` 改为由基准表自己求和（静态块里 `base.values().stream().mapToInt(...).sum()`），单一数据源，两处不会再漂移。修复后为 438/613/525/263。

2. **`scan` 缺文件返回 50000 而不是 40000**（`AiController`）
   `@RequestParam("file")` 默认 `required=true`，Spring 抛 `MissingServletRequestPartException`，全局兜底成了 50000。
   修复：改成 `required=false`，把「没传文件」交给 `validateImage` 抛 `40000 请上传图片`。**校验逻辑收敛到 service 一处，控制器不承担语义。**

> 这两条都属于「编译能过、单元测试也未必能发现，只有真跑一遍才暴露」的问题，面试里可以当作「为什么要做接口联调」的具体例子讲。

---

## 11. 测试后的修复（方案 A：目标摄入不再被静默覆盖）

### 11.1 改了什么

`UserServiceImpl.updateProfile` 里，原来只要变更了性别/生日/身高/体重/活动量且本次没传 `goalIntake`，就会用 `TDEE-500` 覆盖用户目标。现在改为**只有目标为空时才补默认值**：

```java
// 只在从未设过目标时才补默认值
if (user.getGoalIntake() == null && tdee != null) {
    user.setGoalIntake(CalorieCalculator.defaultGoalIntake(tdee));
}
```

新增 `POST /api/v1/user/recalc-goal`：按当前档案重算并写回，档案不全时返回 `40000 档案不完整，请先补齐性别、生日、身高、体重与活动量`。

### 11.2 为什么不加 `goalIntakeCustom` 标记位

记录「这个目标是系统的还是用户设的」听着更精确，但存量数据没有来源信息，回填只能靠猜；而且多一个状态位，之后每处改档案都要同步维护它。方案 A 的规则只有一句：**目标一旦有值就不动，要跟随体重就显式点一下**。少一个状态，少一类 bug。

### 11.3 顺手修掉的三处

| 问题 | 修复 |
|---|---|
| `Content-Type: text/plain` 调 JSON 接口返回 `50000` | 补 `HttpMediaTypeNotSupportedException` / `HttpRequestMethodNotSupportedException` 两个 handler，统一 `40000` |
| `size=101` 被重置成 20（前端以为分页坏了） | 改成 clamp：`size<1 → 20`，`size>100 → 100` |
| 分页、目标相关注释与实际行为不符 | 同步更新注释 |

### 11.4 回归结果

| 用例 | 结果 |
|---|---|
| 设目标 1500 → 改体重 81.5 | 目标仍 1500，TDEE 重算为 2413 ✅ |
| 设目标 1500 → 打卡体重 81.2 | 目标仍 1500 ✅ |
| 显式 `recalc-goal` | 1909 = TDEE 2409 − 500 ✅ |
| 档案不全调 `recalc-goal` | `40000 档案不完整…` ✅ |
| `size=101` / `size=1000` | 均返回 `size=100` ✅ |
| `text/plain` 调 `/record` | `40000 Content-Type 不支持…` ✅ |
| `DELETE /user/profile` | `40000 请求方法不支持: DELETE` ✅ |