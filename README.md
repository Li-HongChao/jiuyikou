# 就一口 · 减脂饮食记录小程序

> 面向减重人群的饮食记录小程序：**拍照识别食物、自动算热量、按 TDEE 给每日额度、做饮食/运动记录与当日汇总**。
> 本仓库包含 **后端服务 + 微信小程序 + 交互原型 + 需求/测试文档**。

![tech](https://img.shields.io/badge/Java-17-orange) ![spring](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen) ![mysql](https://img.shields.io/badge/MySQL-8-blue) ![redis](https://img.shields.io/badge/Redis-cache-red)

---

## 一、项目简介

核心业务闭环：

```
登录 → 完善档案(TDEE) → 查食物库/建个人食材 → 加饮食/运动记录 → 看当日汇总(剩余额度)
```

解决三个问题：
1. **记录门槛高** → 拍照识别食材，模型只输出「食材 + 克重」，热量由食材库计算；
2. **不会算热量** → TDEE（Mifflin-St Jeor）自动算每日摄入目标；
3. **查不到常见菜** → 本地 600+ 菜谱库匹配 + AI 兜底。

---

## 二、仓库结构

```
├── src/                后端源码（Spring Boot）
├── miniprogram/        微信小程序（原生，10 个页面）
├── prototype/          可点击交互原型（单文件 HTML，浏览器直接打开）
├── docs/               需求文档(PRD)、API 契约、测试报告(V1.3~V1.6)
├── scripts/etl/        菜谱数据 ETL（HowToCook → 菜品 SQL）
└── pom.xml
```

> 本地运行必需的 `_datasource/`（菜谱原始数据 109MB）与废弃前端不在仓库内。

---

## 三、技术栈

| 领域 | 技术 |
|---|---|
| 语言 / 框架 | Java 17、Spring Boot 3.5 |
| ORM | MyBatis-Plus（分页、逻辑删除） |
| 鉴权 | Sa-Token（三端统一登录、40100/40101） |
| AI | Spring AI（DeepSeek） |
| 数据库 | MySQL 8、Flyway 版本化迁移（14 张表） |
| 缓存 | Redis（旁路缓存、穿透/击穿/雪崩三防、分布式锁） |
| 存储 | 阿里云 OSS（私有 bucket + 签名 URL） |
| 小程序 | 原生微信小程序（10 个页面 + 自定义组件） |
| 工具 | Lombok、springdoc-openapi（Swagger） |

---

## 四、已实现功能

### 后端
- **账号与鉴权**：三端统一登录；账号模型「手机号主键 + 微信 openid 凭证」，同手机号命中不新建；Sa-Token 三层防护；小程序两步登录
- **档案与 TDEE**：Mifflin-St Jeor 公式、四个活动系数、参数上下限校验
- **食物库**：公共 28 种 + 600+ 菜谱库；**个人食材**增删改查（`is_personal + owner_user_id` 隔离）
- **饮食记录**：增删改查 + 日汇总；**热量由后端算**（`kcal/100g × 克重 / 100`）；编辑整条替换、逻辑删除
- **运动记录**：参与当日汇总抵扣
- **AI 能力**：拍照识别 / 对话问答 / 由菜寻餐 / 由餐寻菜；识别候选集仅「公共食材 + 本人个人食材」防越权
- **缓存三防**：空值缓存防穿透、SETNX 互斥锁防击穿、TTL 随机抖动防雪崩
- **工程质量**：参数校验、全局异常统一 40000/40400/50000、图片服务端压缩（3.1MB → 181KB）、**74 条接口测试用例**

### 微信小程序（miniprogram/）
10 个页面：登录 / 首页（热量环）/ 记录 / 拍照识别 / AI 搭配 / 运动 / 购物清单 / 趋势 / 档案 / 设置。

### 交互原型（prototype/）
浏览器直接打开 `index.html` 即可操作（单文件 HTML，无依赖）。

---

## 五、本地运行

### 后端
```bash
# 1. 建库（Flyway 自动执行迁移）
mysql -uroot -proot -e "CREATE DATABASE diet_ai DEFAULT CHARSET utf8mb4;"

# 2. 环境变量（或改 application-dev.yml）
set DEEPSEEK_API_KEY=sk-xxx
set OSS_ACCESS_KEY_ID=xxx
set OSS_ACCESS_KEY_SECRET=xxx

# 3. 启动
mvn spring-boot:run
# Swagger: http://localhost:8080/swagger-ui.html
```

### 小程序
微信开发者工具 → 导入 `miniprogram/` → 填自己的 AppID → 编译预览。

---

## 六、开发状态

- ✅ 后端 P0 + P1（账号/档案/食物库/记录/运动/AI/缓存）
- ✅ 微信小程序 10 个页面（已联调）
- ✅ 交互原型
- ⏳ 待做：AI 兜底菜谱生成（未命中本地菜库时）、菜品别名表、小程序体验优化

---

## 七、免责声明

AI 输出内容仅供参考，**不构成医疗/营养建议**。
