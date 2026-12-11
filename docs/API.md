# 就一口 · API 接口文档 v1.2

> 三端共用接口契约（微信小程序 / H5 / App，均基于 uni-app + Vue3）。
> 本文档为前后端**并行开发合同**：前端按本文档字段渲染与 mock，后端按本文档实现，联调时以本文档为准，偏差即缺陷。

## 目录

1. [文档说明](#1-文档说明)
2. [通用约定](#2-通用约定)
3. [数据模型](#3-数据模型)
4. [接口明细](#4-接口明细)
5. [热量与计算口径](#5-热量与计算口径)
6. [提示词插槽设计](#6-提示词插槽设计)
7. [三端兼容与部署](#7-三端兼容与部署)
8. [版本记录](#8-版本记录)

---

## 1. 文档说明

| 项 | 值 |
|---|---|
| 接口版本 | `/api/v1/` |
| 协议 | HTTPS + JSON（上传接口 multipart/form-data） |
| 端 | 微信小程序 / H5 / App（同一套接口） |
| 对应原型 | `E:\Project\diet-ai-prototype`（v0.9，10 页交互原型） |
| 前端仓库 | `diet-ai-front`（uni-app / Vue3） |
| 后端仓库 | `diet-ai-backend`（Spring Boot 3 + Spring AI） |

设计原则（对齐原型迭代结论）：

- **简洁 + 分工明确**：聚合接口（面向页面）与领域接口（面向操作）分层，职责单一。
- **调用流畅**：单页面主链路调用 ≤ 1-2 次；单次响应容量小；食物库带版本号本地缓存；图片只传 URL。
- **可扩展**：预留个性化提示词能力（执行模式 + 场景插槽），渐进增强，失败不阻塞主链路。
- **兼容**：一套接口服务三端，纯 HTTP/JSON，无端特定字段。
- **存储实现**：饮食/运动**分表存储**（`t_diet_record` / `t_sport_record`），后端聚合层合并为统一 Record 返回——接口契约与前端不受影响。

---

## 2. 通用约定

### 2.1 Base URL

| 环境 | URL |
|---|---|
| 开发 | `http://localhost:8080/api/v1` |
| 生产 | `https://api.example.com/api/v1`（待定，发布时确定域名） |

### 2.2 鉴权

- 登录接口（`POST /auth/login`）换取 `accessToken`（Sa-Token 签发），有效期 7 天。
- 除 `POST /auth/login`、`POST /auth/sms-code` 外，所有请求头携带：

```
Authorization: Bearer <accessToken>
```

- token 缺失、格式不合法（如漏了 `Bearer ` 前缀）或伪造时返回 `40100`（未登录）；token 过期、被顶下线时返回 `40101`（登录已过期）。
  两者的前端处理可以一致（跳登录页），但排错时要能区分：`40100` 多半是请求头没带对，`40101` 才是真的需要重新登录。

### 2.3 响应结构

统一包裹：

```json
{
  "code": 0,
  "msg": "ok",
  "data": {}
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| code | int | 0 成功；非 0 见错误码 |
| msg | string | 错误描述（成功为 "ok"） |
| data | object/null | 业务数据，按各接口定义 |

### 2.4 错误码

| code | 含义 | 前端处理 |
|---|---|---|
| 40000 | 参数错误（含 Content-Type 不支持、请求方法不支持） | toast msg |
| 40100 | 未登录（缺 token / 格式不对 / 伪造） | 跳登录 |
| 40101 | token 过期 / 被顶下线 | 静默刷新 / 跳登录 |
| 40300 | 无权限 | toast |
| 40400 | 资源不存在 | toast |
| 40900 | 数据冲突（重复记录等） | toast msg |
| 50000 | 服务内部错误 | 通用兜底 toast |
| 50300 | AI 服务超时/不可用 | **静默降级**（见第 6 章） |

### 2.5 数据格式约定

| 项 | 约定 |
|---|---|
| 日期 | `yyyy-MM-dd`（如 2026-10-20） |
| 时间戳 | `yyyy-MM-dd HH:mm:ss` |
| 热量 | int，单位 kcal |
| 体重 | decimal(3,1)，单位 kg |
| 餐次/场景/模式 | 统一枚举 code（见数据模型），前端负责映射中文 |
| 列表 | 按 date / range 裁剪，量小不分页；大量列表加 `limit/offset` |
| 图片 | 一律返回可访问 URL（对象存储），接口永不传输 base64 |

---

## 3. 数据模型

### 3.1 User

```json
{
  "id": 1001,
  "nickname": "小豆",
  "avatar": "https://cdn.example.com/avatar/1001.png",
  "gender": 1,
  "birthDate": "2000-01-01",
  "height": 175,
  "weight": 62.5,
  "targetWeight": 58,
  "activityLevel": "light",
  "tdee": 1834,
  "goalIntake": 1800,
  "mode": "standard",
  "phone": "138****8000",
  "createdAt": "2026-10-20 10:00:00"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| id | long | 用户 ID |
| nickname / avatar | string | 昵称 / 头像 URL |
| gender | int | 性别 0未知/1男/2女（TDEE 计算） |
| birthDate | string | 出生日期 `yyyy-MM-dd`（TDEE 计算年龄） |
| height | int | 身高 cm |
| weight | decimal | 当前体重 kg |
| targetWeight | decimal | 目标体重 kg |
| activityLevel | enum | `sedentary` 久坐 / `light` 轻度 / `moderate` 中度 / `high` 高强度 |
| tdee | int | 每日总消耗（后端计算，见第 5 章） |
| goalIntake | int | 目标摄入 kcal（用户可调，默认 = tdee − 减脂缺口） |
| mode | enum | **执行模式**：`relaxed` 宽松 / `standard` 标准 / `strict` 严格（用于提示词生成） |
| phone | string | 手机号（**脱敏展示**，账号主标识） |
| createdAt | string | 注册时间 |

> **账号模型（v1.2）**：手机号 = 账号主标识（唯一）；微信 openid = 登录凭证（可空）。
> 微信登录强制解析手机号（`wx.getPhoneNumber`），库中存在同手机号 → 登录该账号并绑定 openid；
> 不存在 → 建号（phone + openid 并存）。微信 / 手机号可视为同一账号，无需额外合并逻辑。

### 3.2 Record（饮食 / 运动统一）

一条记录一个 ID，`type` 区分，饮食/运动字段各取所需，其余为 null。

```json
{
  "id": 9001,
  "type": "meal",
  "date": "2026-10-20",
  "meal": "lunch",
  "snackTag": null,
  "name": "宫保鸡丁",
  "kcal": 700,
  "items": [
    { "name": "鸡胸肉", "grams": 180, "kcal": 239 },
    { "name": "花生米", "grams": 25, "kcal": 150 }
  ],
  "exercise": null,
  "createdAt": "2026-10-20 12:30:00"
}
```

```json
{
  "id": 9002,
  "type": "exercise",
  "date": "2026-10-20",
  "meal": null,
  "snackTag": null,
  "name": "跑步",
  "kcal": 250,
  "items": null,
  "exercise": { "met": 8.0, "minutes": 30 },
  "createdAt": "2026-10-20 19:00:00"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| id | long | 记录 ID |
| type | enum | `meal` 饮食 / `exercise` 运动 |
| date | string | 记录日期 `yyyy-MM-dd`（历史记录可补录，不限当天） |
| meal | enum/null | `breakfast` / `lunch` / `dinner` / `snack`，仅 meal 类型 |
| snackTag | enum/null | `snack` 零食 / `fruit` 水果 / `drink` 饮品，仅加餐 |
| name | string | 菜品名 / 运动名 |
| kcal | int | 总热量（饮食）或消耗（运动，后端按 MET 计算） |
| items | array/null | 菜品子项 `{name, grams, kcal}`，**grams 为数值克**（前端拼单位"g"）；拍照识别 / 由餐寻菜 / 由菜寻餐产生的菜品结构；手动单条为 null |
| exercise | object/null | `{met, minutes}`，仅运动类型 |
| createdAt | string | 创建时间 |

> **存储实现（重要）**：DB 层**分表存储**——饮食落 `t_diet_record`（+`t_diet_item` 子项表），运动落 `t_sport_record`；后端聚合层合并为上述统一 Record 返回。**本契约（接口路径、字段、前端渲染）不受存储拆分影响**，前端按 `type` 区分渲染即可。

**餐次枚举**：`breakfast` / `lunch` / `dinner` / `snack`（前端映射：早餐/午餐/晚餐/加餐）。

### 3.3 分餐目标 MealTarget

```json
{
  "breakfast": 500,
  "lunch": 700,
  "dinner": 600,
  "snack": 300
}
```

固定策略（原型口径）：合计 = goalIntake（1800）。

### 3.4 Food（食物库）

```json
{
  "version": 3,
  "groups": [
    {
      "code": "staple",
      "name": "主食",
      "items": [ { "name": "米饭", "kcalPer100g": 116, "proteinPer100g": null, "carbPer100g": null, "fatPer100g": null } ]
    },
    {
      "code": "protein",
      "name": "蛋白质",
      "items": [ { "name": "鸡胸肉", "kcalPer100g": 133, "proteinPer100g": null, "carbPer100g": null, "fatPer100g": null } ]
    },
    {
      "code": "vegetable",
      "name": "蔬菜水果",
      "items": [ { "name": "黄瓜", "kcalPer100g": 15, "proteinPer100g": null, "carbPer100g": null, "fatPer100g": null } ]
    }
  ]
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| version | int | 版本号，前端缓存比对，未变化不重新渲染 |
| groups[].code | enum | `staple` / `protein` / `vegetable` |
| items[].kcalPer100g | int | 每 100g 热量 |
| items[].proteinPer100g / carbPer100g / fatPer100g | decimal/null | **v1 预留，返回 null**（营养素功能下版本设计，字段先行） |

### 3.5 BodyLog（体重）

```json
{ "date": "2026-10-20", "weight": 62.5 }
```

| 字段 | 类型 | 说明 |
|---|---|---|
| date | string | 打卡日期 |
| weight | decimal | 体重 kg |

### 3.6 ShoppingGroup / ShoppingItem（购物清单）

```json
{
  "id": 5001,
  "name": "宫保鸡丁",
  "addedDate": "2026-10-20",
  "items": [
    { "id": 50011, "name": "鸡胸肉", "grams": 180, "kcal": 239, "bought": false }
  ]
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| id | long | 清单组 ID |
| name | string | 菜名（由餐寻菜「加清单」整菜加入） |
| addedDate | string | 加入日期（组头显示，供历史归档） |
| items[].bought | bool | false=需购买（前端显示橙色标签），true=已买（前端整行删除线置灰） |

### 3.7 AIScanResult（拍照识别）

```json
{
  "items": [
    { "name": "米饭", "grams": 100, "kcal": 116, "kcalSource": "db" },
    { "name": "鸡胸肉", "grams": 150, "kcal": 200, "kcalSource": "db" },
    { "name": "炒青菜", "grams": 80, "kcal": 96, "kcalSource": "ai" }
  ],
  "total": 412,
  "tip": "蛋白质够了，蔬菜可以再多一点",
  "verdict": {
    "level": "ok",
    "remainingBefore": 1920,
    "afterMeal": 1508,
    "text": "这顿 412 kcal，吃完还剩 1508 kcal，晚餐正常吃就行"
  },
  "imageUrl": "/api/v1/file/meal/202612/3/8f3c2a1d4b7e49f0a5c6d8e1f2a3b4c5.jpg"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| items | array | 拆解出的食材，最多 8 项；前端可勾选、可改克重 |
| items[].grams | int | 估算可食部克重，0–3000 |
| items[].kcal | int | 库里匹配到的按「每 100g 热量 × 克重」算；没匹配到用模型估值，0–5000 |
| items[].kcalSource | string | `db` / `ai`；`ai` 表示估算值，前端应加淡色提示 |
| total | int | 服务端求和（不采用模型输出的合计） |
| tip | string | 模型给的一句建议，≤ 30 字 |
| verdict | object | 服务端规则结论；**未识别出食物、未设目标或计算异常时为 `null`**（未识别出食物时也不要解读成「0 kcal」） |
| verdict.level | string | `ok` / `tight` / `over` / `unknown` |
| verdict.remainingBefore | int | 识别前的当日剩余额度 |
| verdict.afterMeal | int | 吃完这顿后的剩余，可能为负 |
| verdict.text | string | 带具体数字的一句话结论 |
| imageUrl | string | 压缩后餐食图的**相对路径**，前端拼上服务域名即可渲染；未配图床或上传失败时为 `null`。新建记录时原样回传给 `POST /record` 即可入库 |

**图片处理**：上传图先在服务端压缩（长边 1280、JPEG 质量 0.82、自动纠正 EXIF 方向、PNG 透明铺白），同一份压缩图既用于识别也用于存储。实测 3.1MB 手机原图压到 181KB，识别与存储共用一份，避免两套图对不上。

### 3.8 MatchResult（AI 搭配）

**由菜寻餐**（手头食材 → 推荐菜谱）：

```json
{
  "recipes": [
    {
      "name": "鸡胸肉沙拉",
      "matched": ["鸡胸肉", "黄瓜"],
      "missing": ["生菜"],
      "kcal": 386,
      "tips": "缺 1 样食材，可用菠菜替代"
    }
  ]
}
```

**由餐寻菜**（菜名 → 食材清单）：

```json
{
  "dishes": [
    {
      "id": "d001",
      "name": "宫保鸡丁",
      "desc": "经典川菜，蛋白质 + 坚果",
      "kcal": 687,
      "items": [ { "name": "鸡胸肉", "grams": 180, "kcal": 239 } ]
    }
  ]
}
```

### 3.9 Prompt（提示词）

```json
{
  "scenes": {
    "home": "今天已摄入 1570 kcal，还可吃 380 kcal，晚餐建议蛋白质 + 蔬菜。",
    "record": "严格模式：午餐目标 700 已用 650，加餐请控制在 50 kcal 内。",
    "trend": "近 7 天体重下降 0.3 kg，趋势平稳，继续保持。"
  }
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| scenes | object | key=场景 code，value=提示文案（短文本，单条 < 100 字） |

### 3.10 预留数据模型（v1 仅建表，接口下版本）

| 表 | 用途 | 说明 |
|---|---|---|
| `t_member_info` | 会员信息（1:1 用户） | `member_type` / `start_time` / `expire_time`；本版本无会员接口，后续按需暴露 |
| `t_ai_quota` | AI 每日调用额度 | `daily_total_limit` / `used_count` / `version` 乐观锁；后端内部控成本，无独立接口 |
| `t_ai_call_log` | AI 调用日志 | 成本统计 / 排障 / 审计；随 AI 接口内部写入，无独立接口 |

---

## 4. 接口明细

### 4.1 认证

#### 4.1.1 三端统一登录

`POST /api/v1/auth/login`

请求（JSON，按 `loginType` 分支取参）：

```json
{
  "loginType": "wechat",
  "code": "wx_login_code",
  "phoneCode": "wx_phone_code",
  "nickname": "小豆",
  "avatarUrl": "https://thirdwx.qlogo.cn/..."
}
```

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| loginType | string | 是 | `wechat` / `phone`（三端共用同一入口） |
| code | string | wechat 必填 | 微信 `wx.login` 临时凭证（后端换 openid）；dev 模式传 `"dev"` |
| phoneCode | string | wechat 必填 | 微信 `wx.getPhoneNumber` 手机号快捷验证 code（后端换手机号）；dev 模式传 `"dev"` |
| phone | string | phone 必填；**wechat 的 dev 模式也必填** | 手机号。dev 模式下 wechat 通道靠它模拟 `wx.getPhoneNumber` 的结果，不传会返回 `40000 手机号不能为空`（`openid` 会变成 `dev_null`，无法定位账号） |
| smsCode | string | phone 必填 | 短信验证码（dev 模式固定 `123456`） |
| nickname / avatarUrl | string | 否 | 首次登录建号时用户资料，后续用 `PUT /user/profile` 更新 |

**账号模型**：手机号 = 账号主标识。库中存在同手机号 → 登录该账号（wechat 时补绑 openid）；不存在 → 建号。

响应 data：

```json
{
  "accessToken": "eyJhbGciOi...",
  "user": { "id": 1001, "nickname": "小豆", "mode": "standard" }
}
```

#### 4.1.2 发送短信验证码

`POST /api/v1/auth/sms-code`

请求：`{ "phone": "13800138000" }`

响应 data：`null`（dev 模式验证码固定 `123456`，不真发短信；生产接短信服务商）。

---

### 4.2 用户

#### 4.2.1 当前用户档案

`GET /api/v1/auth/me`

响应 data：完整 `User` 对象（见 3.1）。

#### 4.2.2 更新档案

`PUT /api/v1/user/profile`

请求（JSON，全部可选，传什么改什么）：

```json
{
  "nickname": "小豆",
  "height": 175,
  "weight": 62.3,
  "targetWeight": 58,
  "activityLevel": "light",
  "goalIntake": 1800,
  "mode": "strict"
}
```

| 参数 | 说明 |
|---|---|
| mode | `relaxed` / `standard` / `strict`——**执行模式，提示词生成入参** |

响应 data：更新后的完整 `User`。
注意：更新 `height/weight/activityLevel` 后，后端只重算 `tdee`，**不会改动已有的 `goalIntake`**——目标摄入是用户资产，改体重就静默改动它会让进度条失真。想按新体重调整目标，调 4.2.3 的显式重算接口。

#### 4.2.3 重算目标摄入（显式动作）

`POST /api/v1/user/recalc-goal`

请求体：无。

行为：按当前档案算出 `TDEE - 500`，下限 1200，写回 `goalIntake` 并同步 `tdee`。

响应 data：更新后的完整 `User`。

| 情况 | 返回 |
|---|---|
| 档案完整 | `code=0`，`data.goalIntake` 为新值 |
| 档案不完整（缺性别/生日/身高/体重/活动量） | `40000 档案不完整，请先补齐性别、生日、身高、体重与活动量` |

> 前端用法：档案页放「按当前体重重算目标」按钮，点击后拿返回值直接刷新页面，不要自动触发。

---

### 4.3 首页聚合（1 次调用出整页）

`GET /api/v1/home/overview`

查询参数：无（默认当天）。支持 `?date=2026-10-20` 查看历史某天。

响应 data：

```json
{
  "date": "2026-10-20",
  "intake": 1570,
  "goal": 1800,
  "burn": 150,
  "left": 380,
  "recordCount": 6,
  "meals": {
    "breakfast": { "intake": 430, "target": 500 },
    "lunch":     { "intake": 650, "target": 700 },
    "dinner":    { "intake": 340, "target": 600 },
    "snack":     { "intake": 150, "target": 300 }
  },
  "exercises": [
    { "id": 9002, "name": "跑步", "minutes": 30, "kcal": 150 }
  ],
  "recentRecords": [
    { "id": 9001, "type": "meal", "meal": "lunch", "name": "宫保鸡丁", "kcal": 700, "time": "12:30" }
  ]
}
```

| 字段 | 说明 |
|---|---|
| intake / goal / burn / left | 热量环四值；`left = goal − intake + burn` |
| recordCount | 今日记录数（饮食条数 + 运动条数，即"今日记录 N 次"） |
| meals | 三餐进度（含加餐），intake 超 target 前端显示橙色进度条 |
| exercises | 今日运动列表（供"今日运动"卡片） |
| recentRecords | 最近 5 条（首页"最近记录"卡片，点击进编辑） |

---

### 4.4 记录

#### 4.4.1 按日查询

`GET /api/v1/records?date=2026-10-20`

响应 data：

```json
{
  "date": "2026-10-20",
  "mealTarget": { "breakfast": 500, "lunch": 700, "dinner": 600, "snack": 300 },
  "records": [ /* Record 数组，meal 类型在前按餐次分组，exercise 在后 */ ]
}
```

#### 4.4.2 新增记录

`POST /api/v1/records`

请求：`Record` 对象（不含 id/createdAt）。**后端负责**：
- `type=exercise` 时按 `met × 体重 × minutes/60` 计算 kcal（若前端传了 kcal 以后端计算为准）
- 校验 meal 枚举、date 合法性
- 可选 `imageUrl`：把 `POST /ai/scan` 返回的 imageUrl 原样带上即可。服务端只接受本服务签发的 `/api/v1/file/meal/...` 路径，外链、相对路径、超长串一律静默丢弃（不影响记录创建），避免把任意外部地址写进库

响应 data：完整 `Record`（含 id、imageUrl）。

#### 4.4.3 修改记录

`PUT /api/v1/records/{id}`

请求：部分字段（如修改子项热量后重算的 kcal、运动类型/时长、餐次）。运动换项目传 `{ "name": "跳绳", "exercise": { "met": 11.0, "minutes": 30 } }`，kcal 后端按新 MET 重算。

响应 data：更新后完整 `Record`。

#### 4.4.4 删除记录

`DELETE /api/v1/records/{id}`

响应 data：`null`。删除后前端本地刷新（首页 overview / 记录页）。

#### 4.4.5 餐食图访问

`GET /api/v1/file/meal/{yyyyMM}/{userId}/{32位hex}.jpg`

- **无需登录**：小程序的 `image` 组件带不了 `Authorization` 头，只能匿名读；安全性靠 32 位 UUID 不可枚举 + 后端严格校验路径形状（`meal/\\d{6}/\\d+/[0-9a-f]{32}\\.jpg`），路径穿越与非该形状的 key 一律 404。
- 返回 `image/jpeg`，带 `Cache-Control: public, max-age=31536000`（图片内容不可变，长缓存）。
- 图床未配置或对象不存在返回 404。

> 为什么不直接给 OSS 地址：当前 bucket 所在账号开启了「阻止公共访问」，bucket 级和对象级 ACL 都改不动（`Put public bucket/object acl is not allowed`），直连一律 403。走后端代理后地址稳定，且将来要加行级鉴权只改 `FileController` 一处。

---

### 4.5 食物库（带版本缓存）

`GET /api/v1/foods?version=3`

| 参数 | 说明 |
|---|---|
| version | 前端本地缓存版本号；一致则返回 `{ "version": 3, "groups": null, "cached": true }`，前端直接使用本地数据，**不重新渲染** |

响应 data：见 3.4。首次拉取全量，后续带版本号比对，避免同页面频繁重复拉取。

> **实现变更**：v1.2 起公共列表改为 `GET /api/v1/food/list?category=&keyword=&page=&size=`（服务端分页 + 旁路缓存），上面的 `/foods?version=3` 方案已废弃；详情为 `GET /api/v1/food/{id}`。这两个 GET 是匿名白名单，其余食物接口都需要登录。

#### 4.5.1 个人食材（增 / 改 / 删 / 查）

个人食材写在同一张 `t_food` 表，靠 `is_personal=1` + `owner_user_id` 区分，不污染公共库。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/food/personal` | 新增（同用户同名已存在时直接返回已有那条，幂等） |
| GET | `/api/v1/food/my` | 我的个人食材列表（按 id 倒序） |
| PUT | `/api/v1/food/{id}` | 修改（部分更新，传什么改什么） |
| DELETE | `/api/v1/food/{id}` | 删除（软删除，`is_enable=0`） |

新增请求：`{"foodName":"自制鸡胸丸","kcalPer100g":120,"displayUnit":"100g"}`

修改请求（三个字段都可选，但不能全空）：

```json
{ "foodName": "自制鸡胸丸（改）", "kcalPer100g": 118, "displayUnit": "100g" }
```

| 情况 | 返回 |
|---|---|
| 修改成功 | `code=0`，`data` 为更新后的 Food |
| 三个字段全空 | `40000 没有需要更新的字段` |
| 改名撞上自己另一条同名个人食材 | `40900 已有同名个人食材` |
| 不是本人的食材 / 已删除 / 不存在 | `40400 食物不存在` |
| 删除成功 | `code=0`，`data=null` |

**为什么软删除**：`diet_item` 存的是 `food_id` + 名称/热量快照，物理删会让历史记录引用悬空。置 `is_enable=0` 后列表和详情都查不到，效果等同删除，但历史数据仍可追溯。

---

### 4.6 体重

#### 4.6.1 查询

`GET /api/v1/body?range=7`

| 参数 | 说明 |
|---|---|
| range | `7` / `30` / `90`，默认 7 |

响应 data：

```json
{
  "range": 7,
  "list": [ { "date": "2026-10-13", "weight": 62.8 } ]
}
```

#### 4.6.2 打卡

`POST /api/v1/body`，请求 `{ "weight": 62.5 }`（当日重复提交覆盖）。

响应 data：更新后的 `{ "date": "2026-10-20", "weight": 62.5 }`。

---

### 4.7 趋势（聚合）

`GET /api/v1/trend?range=7`

响应 data：

```json
{
  "range": 7,
  "weights": [ { "date": "10-13", "weight": 62.8 } ],
  "intake":  [ { "date": "10-13", "kcal": 1680 } ]
}
```

前端据此画柱状图（摄入）+ 折线图（体重）联动，切换 range 重新请求。

---

### 4.8 AI

> `scan` 与 `chat` 依赖大模型，超时/不可用返回 `50300`，前端按对应场景降级（见第 6 章）；
> 两个 `match` 是数据库规则检索，没配 key 也能用。

#### 4.8.1 拍照识别

`POST /api/v1/ai/scan`

- Content-Type：`multipart/form-data`
- 参数：
  - `file`：图片，≤ 5MB，JPEG / PNG / WebP
  - `meal`：可选，默认 `lunch`（仅作场景标记，不影响识别）
  - `note`：可选，用户补充的图外信息，如「三格餐盘，每格 120ml」；超 200 字截断

响应 data：`AIScanResult`（见 3.7）。前端渲染为**餐食级**识别卡片：食材明细勾选 + 份量系数（×1.0/1.5/2.0）→ 确认后 `POST /records`。

分工口径：

- **模型只做「是什么 + 多少克」**。系统提示词明确禁止它输出总热量和建议性结论，否则评估目标会污染识别数字（为了把结论说圆，它可能把 800 kcal 估成 600）；
- **合计与结论在服务端算**：热量优先按 `t_food` 每 100g 数据 × 克重，匹配不到才用模型估值并标 `kcalSource=ai`；
- **结论规则**（阈值 0.8 可调）：

| 条件 | level | 文案示例 |
|---|---|---|
| 未设目标摄入 | unknown | 先完善档案，本次只算热量 |
| total ≤ 剩余 × 0.8 | ok | 这顿 412 kcal，吃完还剩 1508 kcal，晚餐正常吃就行 |
| 0.8×剩余 < total ≤ 剩余 | tight | 吃完只剩 120 kcal，主食减三分之一更稳 |
| total > 剩余 | over | 比今天剩下的 300 kcal 还多 180 kcal，建议减量或换清淡的 |

- 库匹配的候选集只有「公共食材 + 本人个人食材」。**别人的个人食材不参与匹配**，否则可以通过识别结果反推出他人私有食物名（横向越权）。

#### 4.8.2 由菜寻餐

`POST /api/v1/ai/match-by-food`

请求：

```json
{ "foods": ["鸡胸肉", "黄瓜"], "meal": "lunch" }
```

响应 data：`MatchResult.recipes`（见 3.8）。规则：按食材覆盖度排序推荐，缺的食材标记（前端划线）。

#### 4.8.3 由餐寻菜

`POST /api/v1/ai/match-by-dish`

请求：

```json
{ "keyword": "鸡丁" }
```

响应 data：`MatchResult.dishes`（见 3.8）。前端渲染餐食卡片：点卡片记入（食用勾选弹窗）、「＋ 加清单」（整菜加入购物清单）。

#### 4.8.4 AI 问答

`POST /api/v1/ai/chat`

请求：

```json
{
  "message": "我今天还能吃多少？",
  "history": [
    { "role": "user", "content": "早饭吃了两个鸡蛋" },
    { "role": "assistant", "content": "两个鸡蛋约 140 kcal，蛋白质 12 克左右。" }
  ],
  "withContext": true
}
```

| 字段 | 必填 | 说明 |
|---|---|---|
| message | 是 | 1–500 字；空 body 或全空白返回 `40000 请输入你想问的问题` |
| history | 否 | 按时间正序，服务端只取最近 10 条，单条超 300 字截断；`role` 只认 `user`/`assistant` |
| withContext | 否 | 默认 `true`：注入档案与当日汇总；传 `false` 则不注入 |

响应 data：

```json
{
  "reply": "今天还能吃 1920 kcal，一口都还没动……",
  "promptTokens": 262,
  "completionTokens": 74,
  "model": "deepseek-flash",
  "contextUsed": true
}
```

实现口径：

- 注入的上下文包括性别/身高/体重/目标体重/活动水平/TDEE/目标摄入/执行模式，以及当日已摄入、剩余、运动消耗、分餐目标；
- `contextUsed=false` 表示本次确实没注入（`withContext=false`，或读档案/汇总失败降级），此时系统提示词会明确要求模型不得编造用户数字；
- `role=system` 会被丢弃，防止前端通过 history 劫持人设；
- token 用量原样返回，供后续额度统计使用；调用失败（超时/限流/余额不足/key 无效）统一 `50300`。

---

### 4.9 提示词（渐进增强，可降级）

`GET /api/v1/assistant/prompts?scenes=home,record,trend`

| 参数 | 说明 |
|---|---|
| scenes | 逗号分隔场景 code，最多 6 个 |

响应 data：`Prompt`（见 3.9）。**无提示词/失败返回 50300 时，前端静默隐藏插槽，不阻塞页面**。

场景枚举与插槽位置：

| scene | 页面插槽位置 |
|---|---|
| home | 首页热量环卡片下方 |
| record | 记录页顶部 |
| scan | 识别结果卡片下方 |
| body | 体重打卡页 |
| trend | 趋势页图表下方 |
| match | 搭配结果下方 |
| shopping | 购物清单页顶部 |
| profile | 我的页顶部 |

---

### 4.10 购物清单（纯采购职能，与记录解耦）

#### 4.10.1 查询

`GET /api/v1/shopping`

响应 data：

```json
{ "groups": [ /* ShoppingGroup 数组，按 addedDate 倒序 */ ] }
```

#### 4.10.2 加入整菜

`POST /api/v1/shopping`

请求：`{ "name": "宫保鸡丁", "items": [ { "name": "鸡胸肉", "grams": 180, "kcal": 239 } ] }`

响应 data：完整 `ShoppingGroup`。同菜名重复加入返回 `40900`（前端 toast「已在购物清单中」）。

#### 4.10.3 标记已买

`PUT /api/v1/shopping/{id}/items/{itemId}`

请求：`{ "bought": true }`（false 恢复为需购买）。

#### 4.10.4 删除整菜

`DELETE /api/v1/shopping/{id}`

响应 data：`null`。

> 注：购物清单不做"转记录"联动（原型 v0.6 定稿：采购与记录两条线彻底独立），删除与标记即全部操作。

---

## 5. 热量与计算口径

| 口径 | 公式 | 备注 |
|---|---|---|
| TDEE | 男性 `10×体重 + 6.25×身高 − 5×年龄 + 5`；女性 `−161`；再 × 活动系数（久坐1.2 / 轻度1.375 / 中度1.55 / 高强度1.725） | 后端计算，更新档案时重算 |
| 目标摄入 | 默认 `TDEE − 500`（减脂缺口），用户可自定义 | 原型示例 1800 |
| 分餐目标 | 早 500 / 午 700 / 晚 600 / 加餐 300（合计 = 目标摄入） | 固定策略，后端返回 |
| 运动消耗 | `MET × 体重(kg) × 时长(h)` | 8 项预置 MET：跑步8.0/快走4.3/骑行6.0/跳绳11.0/力量5.0/游泳6.0/球类7.0/瑜伽3.0；运动记录 kcal 以后端计算为准 |
| 还可吃 | `goalIntake − 已摄入 + 运动消耗` | 首页热量环 |
| 菜品热量 | **勾选子项之和** | 识别/搭配产生的菜品，前端勾选实际食用项后提交 |
| 份量系数 | 识别页 ×1.0 / 1.5 / 2.0，`kcal = 子项合计 × 系数` | 前端计算后提交 |

---

## 6. 提示词插槽设计

**背景**：预留个性化提示能力，用户档案 `mode`（宽松/严格/标准）驱动文案风格，后续可扩展为"按场景 + 当日数据"的个性化建议。

**前端约定**：

1. 每个页面预留 `<ai-tip :scene="'home'">` 插槽组件（原型中可先以占位文本演示）。
2. 页面 `onShow` 时并行请求 `GET /assistant/prompts?scenes=...`，**不阻塞主数据渲染**。
3. 成功且该场景有文案 → 填充插槽；失败（50300/超时）或返回空 → **组件隐藏，页面正常**。
4. 提示词仅作增强展示，不承载业务主流程（记录、计算、保存均不依赖）。

**mode 文案风格（后端生成规则，v1 简版）**：

| mode | 风格 |
|---|---|
| relaxed | 鼓励为主，宽泛建议 |
| standard | 中性建议，给出量化目标 |
| strict | 严格约束，明确缺口与限制 |

示例（strict + record 场景）：`严格模式：午餐目标 700 已用 650，加餐请控制在 50 kcal 内。`

---

## 7. 三端兼容与部署

| 项 | 说明 |
|---|---|
| 协议 | 纯 HTTP/JSON，无端特定字段；鉴权统一 Bearer token |
| H5 | 后端开启 CORS；token 存 localStorage；上线需 https |
| 微信小程序 | request 合法域名白名单配置；token 存 wx.storage；上传走 wx.uploadFile（multipart 字段名 `file`） |
| App | 无域名限制；token 存本地存储；文件上传用 uni.uploadFile |
| 图片 | 前端上传前压缩（长边 ≤1280、JPEG）；服务端再兜底压一次（长边 1280、质量 0.82、纠 EXIF 方向、PNG 透明铺白），识别与存储共用同一份；返回相对路径 `/api/v1/file/meal/...`，各端拼上域名渲染 |
| 版本演进 | 接口统一 `/api/v1/`，破坏性变更升 v2，三端灰度 |
| 时间 | 全链路使用服务器时间，前端不自行换算日期边界 |

**图片存储的环境变量（v1.4）**：AK/SK 只从本机环境变量读，仓库与配置文件中只有占位符，不提交、不打日志。

```powershell
# 用户级环境变量，设一次即可（新开的进程能读到；已运行的 IDEA/终端要重启）
[Environment]::SetEnvironmentVariable('OSS_ACCESS_KEY_ID', '<your-ak>', 'User')
[Environment]::SetEnvironmentVariable('OSS_ACCESS_KEY_SECRET', '<your-sk>', 'User')
[Environment]::SetEnvironmentVariable('OSS_ENDPOINT', 'oss-cn-beijing.aliyuncs.com', 'User')
[Environment]::SetEnvironmentVariable('OSS_BUCKET', 'jyk-dev', 'User')
```

| 变量 | 默认值 | 说明 |
|---|---|---|
| `OSS_ENDPOINT` | `oss-cn-beijing.aliyuncs.com` | 地域节点，不带协议头 |
| `OSS_ACCESS_KEY_ID` | 空 | 为空时整条上传链路跳过，识别照常可用 |
| `OSS_ACCESS_KEY_SECRET` | 空 | 同上 |
| `OSS_BUCKET` | `jyk-dev` | 桶名 |

> 该 AK 建议在阿里云 RAM 里只授予 `jyk-dev` 的 `oss:PutObject` / `oss:GetObject`，不要给账号级全权限；一旦怀疑泄露，直接禁用并换新，代码不用改。

**登录兼容（v1.2）**：三端统一走 `POST /auth/login` 单入口，`loginType` 区分通道——
`wechat`（小程序 / 微信内 H5：wx.login code + getPhoneNumber phoneCode）与 `phone`（App / 浏览器 H5：手机号+验证码）。
手机号为账号主标识，微信 openid 为登录凭证，同手机号命中同一账号（微信登录自动绑定），无独立合并流程。

---

## 8. 版本记录

| 版本 | 日期 | 说明 |
|---|---|---|
| v1.4 | 2026-12-12 | 拍照识别加 `imageUrl`（图存 OSS，服务端压缩长边 1280）；记录支持 `imageUrl` 入库；新增 `GET /api/v1/file/**` 图片代理出口；`/ai/chat` 问答接口 |
| v1.2 | 2026-10-25 | 三端鉴权定稿：`wechat-login` 改为统一入口 `login`（`loginType` 分支）+ 新增 `sms-code`；User 补 `phone`（账号主标识，脱敏返回）；微信 openid 降为登录凭证（可空）；DB V3 迁移（openid 可空 + phone 唯一索引） |
| v1.1 | 2026-10-21 | 数据库定稿同步：User 补 `gender/birthDate`；食材/菜品补营养素预留字段（返回 null）；`grams` 统一数值克；明确分表存储（饮食/运动）与聚合层；新增会员/AI 额度/AI 日志预留表说明 |
| v1.0 | 2026-10-21 | 初稿：对齐原型 v0.9 全部页面与交互结论（购物清单拆分、连续录入、提示词插槽、三端兼容） |

---

*本文件为前后端开发契约，前端 mock 数据、后端实现均以本文档字段为准；字段调整须同步更新本文档并通知对端。*
