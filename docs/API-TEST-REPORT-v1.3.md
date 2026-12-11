# API 测试报告 · v1.3（边界 / 逻辑 / 类别限定 / 功能 / 权限）

> 被测版本：`feature/api-v1.3`（`4817256`）
> 时间：2026-12-11　执行方式：启动真实服务（`java -cp target\classes;…`，profile=dev）+ PowerShell 逐条打接口
> 用例数：137　**PASS 109 / FAIL 11 / INFO 17**
> 说明：11 条 FAIL 里只有 **1 条是代码缺陷**，2 条是文档与实现不一致，7 条是首轮测试未做数据隔离造成的假失败，1 条是用例本身写错。下文逐条拆开。

---

## 一、总体结论

| 维度 | 结论 |
|---|---|
| 边界 | 20 条边界用例全通过（体重 30/300、时长 1/1440、MET 0.5/25、目标 500/6000、身高 120/250、items 50/51、keyword 32/33 全部在预期侧落库或拒绝） |
| 类别限定 | 枚举白名单严格：`mealType`/`snackTag`/`gender`/`activityLevel`/`mode`/`category`/`loginType` 非法值一律 `40000`，大小写敏感（`LUNCH` 被拒） |
| 逻辑 | 增量验证下全部正确：同日覆盖、TDEE 重算、mealTarget 四项和恒等于目标、运动消耗公式、删除回滚、跨天不串数据 |
| 功能 | 主链路 17 个接口串起来 `code=0`，无中断 |
| 权限 | **无越权**：4 类资源跨用户访问一律 `40400`，个人食材对他人和匿名均不可见；白名单精确；登出即时失效；并发打卡无 500 |

---

## 二、权限测试（重点）

这是本轮最该看的部分，结论是**干净的**。

### 2.1 登录态

| 用例 | 期望 | 实际 | 结果 |
|---|---|---|---|
| 无 token 访问 `/auth/me` | 40100 | 40100 | PASS |
| 裸 token（缺 `Bearer `） | 40101 | 40100 | 文档不一致（见 4.3） |
| 伪造 token | 40100 | 40100 | PASS |
| 登出后旧 token 访问 `/auth/me` | 40100 | 40100 | PASS |

### 2.2 白名单精确性

| 用例 | 期望 | 实际 | 结果 |
|---|---|---|---|
| 匿名 `GET /food/list` | 放行 | 0 | PASS |
| 匿名 `GET /food/7` | 放行 | 0 | PASS |
| 匿名 `GET /food/abc`（非纯数字） | 拦截 | 40100 | PASS |
| 匿名 `GET /food/my` | 拦截 | 40100 | PASS |
| 匿名 `POST /food/personal` | 拦截 | 40100 | PASS |
| 无 token `/body`、`/sport/lib`、`/shopping`、`/assistant/prompts`、`/ai/*` | 拦截 | 均 40100 | PASS |

白名单用「路径 + 纯数字」双条件，`/food/{id}` 不会被 `/food/my` 蹭到，这个设计是对的。

### 2.3 横向越权（B 账号操作 A 的数据）

| 资源 | 越权动作 | 结果 |
|---|---|---|
| 运动记录 | B 删除 A 的 `sport/{id}` | `40400 运动记录不存在` |
| 购物清单 | B 删除 A 的 `shopping/{id}` | `40400 购物清单不存在` |
| 购物明细 | B 改 A 的 `shopping/{id}/items/{itemId}` | `40400 购物清单不存在` |
| 饮食记录 | B 删除 A 的 `record/{id}` | `40400 饮食记录不存在` |
| 饮食记录 | B 用完整 body 改 A 的 `record/{id}` | `40400 饮食记录不存在` |
| 个人食材 | B 读 A 的 `food/{id}` | `40400 食物不存在` |
| 个人食材 | 匿名读 A 的 `food/{id}` | `40400 食物不存在` |
| 列表/汇总 | B 的 `/record`、`/sport`、`/food/list`、`/record/summary` | 均不含 A 的数据（count=0、totalKcal=0） |

**结论**：所有带 `{id}` 的写操作都做了 `user_id` 归属校验，且统一返回 `40400` 而不是 `40300`——不泄露「这条数据存在但不属于你」，这个选择是对的。之前担心的「个人食材被他人看到」没有发生。

一个细节：越权请求带的是**合法 body** 才走到归属校验；带不合法 body 会先被参数校验拦住返回 `40000`。说明校验顺序是「参数 → 归属」，不是漏洞，但意味着 400/404 的返回顺序依赖入参完整度。

### 2.4 并发

| 用例 | 结果 |
|---|---|
| 6 个并发请求同日打卡 | 全部 `code=0`，无 500 |
| 并发后当日快照条数 | 仍为 1（`uk_user_date` 兜底生效） |

---

## 三、逻辑测试

首轮用「绝对值断言」跑出 7 条 FAIL（`exerciseKcal=61793`、`totalKcal=931` 之类），排查后确认是**测试数据互相污染**——边界测试往同一天灌了 `durationMin=1440`、`met=25` 等极端记录，汇总把这些全算进去了，这恰恰证明「按 userId + date 汇总」是对的。

改成**增量断言**（记录基线 → 操作 → 比对差值）后全部 PASS：

| 用例 | 期望 | 实际 | 结果 |
|---|---|---|---|
| 新增 200g 鸡胸肉 → `totalKcal` 增量 | +266 | +266 | PASS |
| `remaining` 同步减 | −266 | −266 | PASS |
| 删除记录后 `totalKcal` 回基线 | 998 | 998 | PASS |
| 昨天记录不影响今天汇总 | 无变化 | 无变化 | PASS |
| 运动 30min（8.0×82×0.5） | +328 | +328 | PASS |
| `netRemaining = remaining + exerciseKcal` | 等式成立 | 成立 | PASS |
| 改 60min | +656 | +656 | PASS |
| 删除运动后 `exerciseKcal` 回基线 | 61947 | 61947 | PASS |
| 昨天运动不影响今天 | 无变化 | 无变化 | PASS |
| 同日两次打卡只留一条，取最后一次值 | 1 条 / 82.2 | 1 条 / 82.2 | PASS |
| 打卡同步档案体重 | 82.2 | 82.2 | PASS |
| 打卡后 TDEE 重算 | 2423（Mifflin-St Jeor×1.375） | 2423 | PASS |
| `mealTarget` 四项和 = goalIntake（1200/1920/2500 三组） | 相等 | 相等 | PASS |
| 重复删除同一条 | 40400 | 40400 | PASS |
| 购物清单同名 | 40900 | 40900 | PASS |

---

## 四、发现的问题

### 4.1 【P1 · 代码缺陷】改档案体重会重置用户自定义的目标摄入

复现：

1. `PUT /user/profile {"goalIntake":1500}` → 目标 1500
2. `POST /body {"weight":82.0}`（打卡）→ 目标**仍是 1500** ✅
3. `PUT /user/profile {"weight":81.8}`（改档案）→ 目标**变成 1917** ❌

成因在 `UserServiceImpl.updateProfile`：

```java
if (!customGoal && tdee != null) {
    user.setGoalIntake(CalorieCalculator.defaultGoalIntake(tdee));
}
```

只要本次请求没带 `goalIntake` 且触发了 `recalc`（性别/生日/身高/体重/活动量任一变更），就会用 `TDEE-500` 覆盖。而 `BodyServiceImpl` 打卡走的是「为空才补默认值」，两条路径行为不一致。

后果：用户辛苦调好的 1500 目标，改一次体重就被系统悄悄改成 1917，且没有任何提示。首页进度条立刻失真。

建议（二选一，需你确认后再动）：

- **A（推荐）**：与打卡路径对齐——只有 `goalIntake == null` 时才自动补；另给一个 `POST /user/recalc-goal` 让用户主动「按当前体重重算目标」。
- **B**：加 `goalIntakeCustom` 标记位，标记为自定义的永不覆盖，未标记的跟随体重变动。改动更大，需要迁移脚本。

### 4.2 【P3 · 异常码】Content-Type 非 JSON 返回 50000

`POST /record` 带 `Content-Type: text/plain`，实际返回 `200 + 50000 服务内部错误`。
原因：`HttpMediaTypeNotSupportedException` 没进 `GlobalExceptionHandler`，落到兜底 `Exception`。

建议：补一个 handler 映射到 `40000`（媒体类型不支持）。同时也顺手补 `HttpRequestMethodNotSupportedException`。

### 4.3 【P3 · 契约不一致】三处文档与实现不符

| 项 | 文档/注释写的 | 实际 |
|---|---|---|
| 裸 token（无 `Bearer`） | `40101 登录已过期` | `40100 未登录` |
| 微信 dev 登录 | 「code/phoneCode 传 `dev` 即可放行」 | 还需额外传 `phone`，否则 `40000 手机号不能为空`（`openid` 会变成 `dev_null`） |
| 分页 `size` | 未说明上限 | `size>100` 时**不 clamp 到 100，而是重置成 20**；`page<1` 静默纠正为 1 |

第 3 条的行为值得改：前端传 `size=50` 正常，传 `size=101` 直接掉回 20，用户会以为分页坏了。建议 clamp：`size = min(max(size,1), 100)`。

### 4.4 【P3 · 功能缺口】个人食材只有「增」和「查」

`IFoodService` 只有 `createPersonal` / `listMy` / `detail`，没有改和删。建错了的个人食材只能永久躺在列表里。
`A的私房食材`（id=31）就是我测试时造的，现在删不掉，需要手工执行 SQL 清。

建议补 `PUT /food/{id}` 和 `DELETE /food/{id}`（仅限本人 + `is_personal=1`）。

### 4.5 【P3 · 语义】微信 code 非法返回 50000

传 `code=bad&phoneCode=bad` → `50000 微信登录未配置（生产需 appid/secret）`。
对前端来说这像是「服务挂了」，实际是「入参不对 / 环境没配」。建议 dev 分支下用 `40000` 明确说是 code 无效。

---

## 五、信息类观察（不算缺陷，但要知道）

- `GET /food/list?page=0`、`page=-1` → 静默纠正为第 1 页，不报错。行为可接受，建议前端也别依赖负数。
- `GET /assistant/prompts` 传 7 个 scenes → 只返回 6 个；传未知 scene → 该 key 直接不出现（不是空字符串）。前端按 `scenes.xxx` 取值并判空，是兼容的。
- `POST /shopping` 的 `items=50` 成功、`51` 被拒，边界正好卡在 `@Size(max=50)`。
- `keyword` 传 `' or '1'='1` → 正常返回 0 条，`like` 转义生效，无 SQL 注入迹象。

---

## 六、复现方式

```powershell
$env:JAVA_HOME='D:\tool\JDK17'
Set-Location 'E:\Project\diet-ai-backend'
& 'D:\tool\apache-maven-3.9.9\bin\mvn.cmd' -q -o compile
& 'D:\tool\apache-maven-3.9.9\bin\mvn.cmd' -q dependency:build-classpath -Dmdep.outputFile=target\cp.txt -Dmdep.includeScope=runtime
java -cp "target\classes;$(Get-Content target\cp.txt -Raw)" com.jiuyikou.JiuyikouApplication
```

测试脚本：`target\api-test.ps1`（首轮，覆盖五类共 115 条）、`target\api-test2.ps1`（第二轮，增量式逻辑 + 补充权限/安全 22 条）。
两个脚本都在 `target\` 下，`mvn clean` 会清掉；要长期保留得挪到 `scripts\`。

**测试数据已清理**：本轮造的运动记录、饮食记录、购物清单、异常体重快照已逐条删除，A 账号档案恢复为 `gender=1 / 1998-05-20 / 172cm / 82kg / light / standard / goalIntake=1923`，`summary` 归零。唯一残留是个人食材 `A的私房食材`（id=31），因为缺删除接口。

---

## 七、建议的处理顺序

1. 4.1 目标摄入被覆盖 —— 唯一影响真实用户数据的问题，先定方案（A 或 B）。
2. 4.4 个人食材缺改删 —— 功能缺口，补两个接口。
3. 4.2 媒体类型异常码 + 4.3 分页 clamp —— 各几行代码，顺手带上。
4. 4.3 裸 token / 微信 dev 的两处文档 —— 改注释与 `API.md`，不用改代码。

---

## 八、修复进展（2026-12-11 晚，方案 A）

| 编号 | 问题 | 状态 | 处理 |
|---|---|---|---|
| 4.1 | 改档案体重重置自定义目标 | **已修复** | `UserServiceImpl` 改为「目标为空才补默认值」；新增 `POST /user/recalc-goal` 供用户显式重算 |
| 4.2 | 非 JSON 请求体返回 50000 | **已修复** | 补 `HttpMediaTypeNotSupportedException`、`HttpRequestMethodNotSupportedException` 两个 handler → `40000` |
| 4.3 | `size>100` 重置为 20 | **已修复** | 改为 clamp 到 100 |
| 4.3 | 裸 token 返回 `40100`（文档写 40101） | 待改文档 | 代码行为无问题，`API.md` 待统一口径 |
| 4.3 | 微信 dev 登录需额外传 `phone` | 待改文档 | `WechatClient` 注释已说明「手机号 = 请求传的 phone」，`API.md` 待补 |
| 4.4 | 个人食材无改/删接口 | **未做** | 待定范围（需确认是否本期补） |
| 4.5 | 微信 code 非法返回 50000 | 未做 | 优先级低，dev 联调时可接受 |

回归验证（修复后重跑）：

| 用例 | 结果 |
|---|---|
| 设目标 1500 → 改体重 81.5 | 目标仍 1500，TDEE 2413 ✅ |
| 设目标 1500 → 打卡体重 81.2 | 目标仍 1500 ✅ |
| 显式 `recalc-goal` | 1909 = 2409 − 500 ✅ |
| 档案不全调 `recalc-goal` | `40000 档案不完整…` ✅ |
| `size=101` / `size=1000` | 均 `size=100` ✅ |
| `text/plain` 调 `/record` | `40000 Content-Type 不支持…` ✅ |
| `DELETE /user/profile` | `40000 请求方法不支持: DELETE` ✅ |