# 就一口 · 减脂饮食记录小程序（后端）

> 一个面向减重人群的饮食记录后端：拍照识别食物、自动算热量、按 TDEE 给每日额度、做饮食/运动记录与当日汇总。
> 技术栈：**Spring Boot 3.5 + MyBatis-Plus + Sa-Token + Spring AI + Flyway + MySQL + Redis + 阿里云 OSS**。

---

## 一、项目简介

「就一口」是一个减脂饮食记录小程序的后端服务。核心业务闭环：

```
登录 → 完善档案(TDEE) → 查食物库/建个人食材 → 加饮食记录/运动记录 → 看当日汇总(剩余额度)
```

主要解决三个问题：
1. **记录门槛高** → 拍照识别食材，模型只输出「食材 + 克重」，热量由食材库计算；
2. **不会算热量** → TDEE（Mifflin-St Jeor）自动算每日摄入目标；
3. **查不到常见菜** → 本地 600+ 菜谱库匹配 + AI 兜底。

---

## 二、技术栈

| 领域 | 技术 |
|---|---|
| 语言 / 框架 | Java 17、Spring Boot 3.5 |
| ORM | MyBatis-Plus（分页、逻辑删除） |
| 鉴权 | Sa-Token（三端统一登录、40100/40101） |
| AI | Spring AI（DeepSeek） |
| 数据库 | MySQL 8、Flyway 版本化迁移（14 张表） |
| 缓存 | Redis（旁路缓存、穿透/击穿/雪崩三防、分布式锁） |
| 存储 | 阿里云 OSS（私有 bucket + 签名 URL） |
| 工具 | Lombok、springdoc-openapi（Swagger） |

---

## 三、已实现功能

### 1. 账号与鉴权（P0）
- 三端（小程序 / H5 / App）统一登录入口；
- 账号模型：**手机号主键 + 微信 openid 凭证**，同手机号命中不新建账号，从模型上消除账号合并；
- Sa-Token 三层防护（拦截器白名单 / 异常映射 40100·40101 / 统一 Result 契约）；
- 小程序两步登录。

### 2. 档案与 TDEE
- 身体信息、活动水平、目标体重、执行模式；
- TDEE = BMR（Mifflin-St Jeor）× 活动系数；
- 参数上下限（身高 120–250、体重 30–300、年龄 12–65）。

### 3. 食物库与个人食材
- 公共食物库（28 种常见食材，分 staple/protein/vegetable/other）；
- **个人食材**：用户可增删改查自己的食材，`is_personal + owner_user_id` 隔离，**不污染公共库**；
- 个人食材不写共享缓存，详情/引用都做归属校验（防横向越权）。

### 4. 饮食记录
- 一条记录 = 用户 + 日期 + 餐次 + 明细快照列表；
- **热量由后端算**：`round(kcal/100g × 克重 / 100)`，前端不可传 kcal；
- 增 / 删 / 改 / 按日期查 / 日汇总；
- **编辑 = 整条替换**（删旧明细 + 插新明细，同事务），日期不可改；
- 删除为逻辑删除。

### 5. 运动记录（P1）
- 记录运动消耗，参与当日汇总抵扣（`netRemaining = goalIntake − 摄入 + 运动消耗`）。

### 6. AI 能力（P0）
| 接口 | 说明 |
|---|---|
| `POST /api/v1/ai/scan` | 拍照识别：模型只输出「食材 + 克重」，热量由食材库算 |
| `POST /api/v1/ai/chat` | 对话问答：注入用户档案 + 当日数据，无数据不编造 |
| `POST /api/v1/ai/match-by-food` | 由菜寻餐：手头食材 → 可做菜品（匹配/缺料） |
| `POST /api/v1/ai/match-by-dish` | 由餐寻菜：菜名 → 食材清单 |

安全约束：
- 识别候选集 **仅公共食材 + 本人个人食材**，防横向越权；
- 提示词禁 `system` 角色、无数据不编造、模型不做医疗诊断。

### 7. 缓存三防
- **穿透**：查不到的数据写 `__EMPTY__` 占位，短 TTL 60s；
- **击穿**：热点 key 过期瞬间用 `SETNX` 互斥锁（锁 key 按业务 id），只放一个请求回源；
- **雪崩**：TTL 300s + 随机 0–60s 抖动；
- 降级：Redis 异常时直接查库，接口不因缓存故障不可用。

### 8. 工程与质量
- 参数校验（DTO 层上下限 + 枚举）、全局异常统一 40000/40400/50000；
- 图片服务端压缩（长边 1280、JPEG 0.82、EXIF 纠偏，3.1MB → 181KB），识别与存储共用；
- **74 条接口测试用例**（边界 / 逻辑 / 类别 / 权限 / 功能）见 `docs/测试报告_V1.3.md`；
- Flyway 迁移 + 624 道菜谱种子数据。

---

## 四、目录结构

```
docs/                 需求文档、API 契约、测试报告
scripts/etl/          HowToCook 菜谱解析 → 生成菜品 SQL
src/main/java/        Java 源码（controller/service/mapper/entity/dto/config）
src/main/resources/db/migration/   Flyway 迁移（V1–V4）
```

---

## 五、本地运行

```bash
# 1. 建库并跑迁移（Flyway 自动执行）
mysql -uroot -proot -e "CREATE DATABASE diet_ai DEFAULT CHARSET utf8mb4;"

# 2. 配置环境变量（或直接改 application-dev.yml）
set DEEPSEEK_API_KEY=sk-xxx
set OSS_ACCESS_KEY_ID=xxx
set OSS_ACCESS_KEY_SECRET=xxx

# 3. 启动
mvn spring-boot:run
# Swagger: http://localhost:8080/swagger-ui.html
```

---

## 六、开发状态

- ✅ P0：账号/鉴权、档案与 TDEE、食物库、饮食记录、AI 识别/问答
- ✅ P1：运动记录、缓存三防、个人食材
- ⏳ 待做：前端小程序、AI 兜底菜谱生成、菜品别名表

---

## 七、免责声明

AI 输出内容仅供参考，**不构成医疗/营养建议**。
