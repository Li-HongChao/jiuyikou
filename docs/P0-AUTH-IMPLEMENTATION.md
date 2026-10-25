# P0 用户与鉴权 · 实现说明（面试话术向）

> 项目：**就一口** —— 减脂饮食记录小程序（微信小程序 / H5 / App 三端共用）
> 技术栈：uni-app + Vue3（前端）/ Spring Boot 3.5 + MyBatis-Plus + Sa-Token + Spring AI（后端）
> 本文档按 **为什么 / 怎么做 / 做了哪些** 三部分组织，并附面试话术要点。
> 对应契约：`docs/API.md` v1.2；数据库迁移：`V1__init.sql` / `V2__seed_dish.sql` / `V3__auth_phone.sql`

---

## 一、为什么（背景与决策依据）

### 1.1 为什么做这个模块

三端共用一套后端接口，**登录是所有业务的前提**。首页热量环、记录、AI 搭配、购物清单全部依赖用户身份，所以鉴权是第一个开发的模块（P0），后续模块（记录/趋势/AI/购物）全部挂在它之上。

### 1.2 为什么用「手机号为主键、微信 openid 为凭证」的账号模型

这是本轮最重要的设计决策，推翻了我最初的"纯微信 openid"方案：

- **事实约束**：三端登录能力完全不同——
  | 端 | 可用凭证 |
  |---|---|
  | 微信小程序 | `wx.login` → openid；`wx.getPhoneNumber` → 手机号 |
  | 微信内 H5 | 网页授权 openid（与小程序同一体系） |
  | App / 浏览器 H5 | 无微信环境，只能手机号 + 验证码 |

- **决策**：以**手机号为账号主标识（唯一索引）**，微信 openid 降级为**登录凭证（可空）**。微信登录强制解析手机号，库中存在同手机号 → 登录该账号并**绑定 openid**；不存在 → 建号（phone + openid 并存）。
- **收益**：微信 / 手机号天然是同一账号，**无需额外的账号合并逻辑**（合并是 v1 常见的坑：记录、热量历史都要归并，复杂度高）；三端登录只改入口参数，业务层零感知。
- **配套 DB 迁移（V3）**：`openid` 改可空 + 新增 `phone` 唯一索引（MySQL 唯一索引允许多个 NULL，双通道不冲突）。

### 1.3 为什么这些技术选型

| 选型 | 理由（可讲出的对比） |
|---|---|
| Sa-Token（vs Spring Security） | 个人项目要"轻 + 快"：Sa-Token 一个 starter 搞定登录/踢人/多端，注解 + 路由双写法；Spring Security 配置重、学习曲线陡，对这种纯 Bearer token 场景是过度设计 |
| 统一登录入口 `POST /auth/login` + `loginType` | 三端前端只封装一个 `login()`；后端 `AuthService` 内部分支，token 签发逻辑唯一（契约第 7 章既定方向） |
| MyBatis-Plus | 单表 CRUD 零 SQL；`@TableLogic` 软删除、`LambdaQueryWrapper` 防注入；分页插件开箱即用 |
| Flyway | 数据库版本管理：`V1` 建表、`V2` 种子数据、`V3` 结构演进，团队/部署环境结构一致，可审计 |
| Spring Boot 3.5 + Spring AI 1.0 | 为 P4 AI 模块（拍照识别/搭配）打底；OpenAI 兼容协议可切换豆包 Ark / DeepSeek |

---

## 二、怎么做（方案与实现）

### 2.1 账号模型与登录流程

```
POST /api/v1/auth/login
{
  "loginType": "wechat" | "phone",   // 三端共用单入口
  "code": "wx.login 临时凭证",         // wechat 分支必填 → openid
  "phoneCode": "getPhoneNumber code", // wechat 分支必填 → 手机号
  "phone": "138...",                  // phone 分支必填
  "smsCode": "123456"                 // phone 分支必填
}
```

核心逻辑（`AuthServiceImpl.login`）：

```java
switch (loginType) {
  case "wechat" -> { openid = wechatClient.getOpenid(code, phone);
                     phone  = wechatClient.getPhone(phoneCode, phone); }
  case "phone"  -> { smsService.verify(phone, smsCode); }
}
user = userMapper.selectOne(phone 等值查询);
if (user == null) → 建号（phone + openid + 默认档案）
else if (user.openid 为空) → 绑定 openid（同一账号，不新建）
StpUtil.login(user.id) → accessToken
```

### 2.2 鉴权链路（三层防护）

1. **拦截器**（`SaTokenConfigure`）：`SaRouter.match("/api/v1/**").notMatch("/api/v1/auth/**").check(StpUtil::checkLogin)`——全局默认校验，新增接口零配置自动受保护
2. **异常映射**（`GlobalExceptionHandler`）：`NotLoginException` 按类型映射——token 缺失/无效 → `40100` 未登录；过期/被顶 → `40101` 登录已过期（前端统一跳登录并静默刷新）
3. **响应契约**：统一 `Result{code,msg,data}` + 错误码表（40000/40100/40101/40300/40400/40900/50000/50300）

### 2.3 热量口径（`CalorieCalculator`，纯静态工具可单测）

```
BMR（Mifflin-St Jeor）= 10×体重 + 6.25×身高 − 5×年龄 + (男 5 / 女 −161)
TDEE = BMR × 活动系数（久坐1.2 / 轻度1.375 / 中度1.55 / 高强度1.725）
goalIntake = 用户自定义（传了就用）｜默认 TDEE − 500（下限 1200）
```

触发：`PUT /user/profile` 变更身高/体重/性别/生日/活动水平 → 重算；资料不完整（性别未知等）→ 返回 null 不硬算，前端引导完善档案。

### 2.4 开发期联调策略（关键工程实践）

无微信 appid/secret、无短信服务商，本地无法真实联调——**dev 开关**（`app.login.dev-enabled`）：

| 场景 | dev 行为 | 生产行为 |
|---|---|---|
| 微信登录 | `code="dev"` → openid=`dev_{phone}` | 真实 `code2session` |
| 手机号验证码 | 固定 `123456`，不真发短信 | 短信服务商 + Redis 存码 5 分钟 |
| 微信手机号 | `phoneCode="dev"` → 用请求 phone | 真实 `getuserphonenumber` |

**好处**：Swagger 全流程可跑、前端可 mock、生产只改配置不换代码（真实实现代码已就位，配了 key 即生效）。

### 2.5 分层与包结构

```
controller/   AuthController(login/sms-code/me) + UserController(profile)
service/      AuthService(登录) + UserService(档案) + SmsService(验证码)
config/       WechatClient(微信接口) + SaTokenConfigure + GlobalExceptionHandler
common/       Result + ErrorCode + BizException + CalorieCalculator + UserContext
entity/dto    User + LoginReq/LoginResp/UserVO/ProfileUpdateReq
```

关键实践：`UserVO` 裁剪内部字段（deleted/status 不外露）、手机号**脱敏**返回（138****8000）、`UserContext` 统一取当前用户。

---

## 三、做了哪些（产出与验证）

### 3.1 交付物

| 类型 | 内容 |
|---|---|
| 接口 | `POST /auth/login`（三端单入口）· `POST /auth/sms-code` · `GET /auth/me` · `PUT /user/profile` |
| 代码 | 15 个 Java 文件（entity/mapper/dto/service/controller/config/common） |
| 数据库 | `V3__auth_phone.sql`（openid 可空 + phone 唯一索引），Flyway 三版迁移全绿 |
| 文档 | `API.md` v1.2（契约同步：wechat-login → login 单入口、User 加 phone） |

### 3.2 验证结果（全部实际跑通，非口头）

| # | 用例 | 结果 |
|---|---|---|
| 1 | 微信登录(dev) 新号 | ✅ code=0，自动注册 id=1，返回 accessToken |
| 2 | 手机号登录同号 | ✅ 命中同一账号（同 token 同 id）——验证"同手机号=同一账号" |
| 3 | 未带 token 访问 | ✅ 40100 未登录 |
| 4 | 带 token 访问 me | ✅ 200，档案含脱敏手机号 199****0001 |
| 5 | profile 更新（男/175/62.5/light/2000） | ✅ TDEE=2191、goalIntake=1691，**与公式手算完全一致** |
| 6 | 数据库核验 | ✅ V1/V2/V3 迁移 success=1；phone 唯一索引；openid 绑定并存 |

### 3.3 过程中踩过的坑（面试加分项）

1. **MyBatis-Plus 3.5.9 分页插件被拆到独立模块**（`mybatis-plus-jsqlparser`）：`PaginationInnerInterceptor` 编译找不到 → 补依赖解决。**教训**：升级小版本也要读 release notes。
2. **Boot 3.3 → 3.5 依赖下载慢**：中央仓库直连 10 分钟挂起 → 配置阿里云镜像（`~/.m2/settings.xml`）后分钟级完成。
3. **Flyway V3 SQL 语法**：MySQL 列定义 `COMMENT` 必须在 `AFTER` 之前，首版顺序写反 → 1064。修复 + 清理 `flyway_schema_history` 失败记录后重跑，全程 5 分钟闭环。
4. **MySQL 原子 DDL**：V3 失败后表未被部分修改（openid 未变），确认了 MySQL 8 单条 ALTER 的原子性，避免脏结构。

---

## 四、面试话术速记

### 4.1 一句话项目定位

> 三端共用的减脂饮食记录小程序，我负责后端：Spring Boot + MyBatis-Plus + Sa-Token + Spring AI，先定接口契约（前后端并行合同）再开发，已完成用户鉴权与 TDEE 热量体系。

### 4.2 高频追问应答

**Q：为什么不用 Spring Security？**
> 需求是纯 Bearer token 鉴权，无 OAuth2/复杂 RBAC。Sa-Token 一个依赖 + 一个拦截器实现"全局默认校验 + 白名单放行"，配置成本远低于 Security，且支持多端登录/踢人，契合三端场景。

**Q：三端登录怎么统一？**
> 单入口 `POST /auth/login` + `loginType` 分支。核心决策是账号模型：手机号为主键、微信 openid 为可空凭证——微信登录强制解析手机号，同号命中同一账号自动绑定，**从模型上消灭了账号合并问题**。

**Q：TDEE 怎么算的？**
> Mifflin-St Jeor 公式算 BMR，乘活动系数（1.2/1.375/1.55/1.725）得 TDEE，默认目标 = TDEE−500。纯静态工具类可单测；资料不完整不硬算，返回 null 引导完善。实测 175/62.5/light 男 → 2191，手算一致。

**Q：没有微信资质怎么联调？**
> dev 开关：code/phoneCode 传 `"dev"` 即模拟通过、验证码固定 123456。真实微信/短信调用代码已就位，生产只改配置。开发期全流程可跑，前端可并行 mock。

**Q：数据库演进怎么管理？**
> Flyway 版本化迁移（V1 建表 → V2 种子数据 → V3 结构演进），结构可审计、环境一致。踩过 V3 语法坑（MySQL COMMENT/AFTER 顺序），靠 Flyway 失败记录清理 + 原子 DDL 无脏结构，5 分钟闭环。

### 4.3 可扩展点（主动展示架构意识）

- `mode`（relaxed/standard/strict）已入库 → P5 提示词个性化
- 会员表 `t_member_info` / AI 额度 `t_ai_quota`（乐观锁）已建表 → 商业化与成本控制
- 图片开发期本地映射、生产换 OSS，接口契约不变
- 移动端 token 7 天 + `40101` 静默刷新约定，前端请求层统一处理

---

## 五、后续规划（P1→P6）

P1 基础数据（食物库版本缓存）→ P2 记录（分表+子项）→ P3 首页聚合/趋势 → P4 AI（识别/搭配）→ P5 提示词 → P6 购物清单。每个阶段独立可验收（Swagger + curl 用例）。
