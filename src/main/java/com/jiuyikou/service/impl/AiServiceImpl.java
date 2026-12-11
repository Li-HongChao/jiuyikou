package com.jiuyikou.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.dto.AiChatReq;
import com.jiuyikou.dto.AiChatTurn;
import com.jiuyikou.dto.AiChatVO;
import com.jiuyikou.dto.AiItemVO;
import com.jiuyikou.dto.AiScanVO;
import com.jiuyikou.dto.MatchByFoodReq;
import com.jiuyikou.dto.MatchDishVO;
import com.jiuyikou.dto.MatchRecipeVO;
import com.jiuyikou.dto.RecordSummaryVO;
import com.jiuyikou.dto.UserVO;
import com.jiuyikou.entity.Dish;
import com.jiuyikou.entity.DishItem;
import com.jiuyikou.mapper.DishItemMapper;
import com.jiuyikou.mapper.DishMapper;
import com.jiuyikou.service.IAiService;
import com.jiuyikou.service.IRecordService;
import com.jiuyikou.service.IUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 三能力实现
 *
 * 设计取舍（重要）：
 * 只有「拍照识别」真正需要模型——它要把像素翻译成食材，规则做不到。
 * 「由菜寻餐」「由餐寻菜」本质是食材名的集合匹配，用数据库检索反而更稳、更便宜、结果可复现，
 * 所以这两个接口做成规则检索，不调模型。这样即使没配 AI key，两个搭配功能依然可用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiServiceImpl implements IAiService {

    /** 图片上限 5MB，超过直接拦，别把大图塞给模型 */
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    /** 识别结果最多 8 项，防止模型输出一长串 */
    private static final int MAX_SCAN_ITEMS = 8;

    /** 搭配推荐上限 */
    private static final int MAX_RECIPES = 5;

    /** 单次提问上限，超了直接拒，别拿长文本烧 token */
    private static final int MAX_CHAT_MESSAGE_LEN = 500;

    /** 历史最多带 10 条消息（约 5 轮），再往前模型也用不上，纯烧钱 */
    private static final int MAX_HISTORY_MESSAGES = 10;

    /** 单条历史内容裁剪长度，防止某一条把上下文撑爆 */
    private static final int MAX_HISTORY_CONTENT_LEN = 300;

    private static final String SCAN_SYSTEM = """
            你是减脂餐营养估算助手。用户会发一张餐食照片，你要识别其中可食用的食材并估算热量。
            硬性要求：
            1. 只输出 JSON，不要任何解释文字，不要 markdown 代码块；
            2. 输出格式固定为 {"items":[{"name":"鸡胸肉","grams":150,"kcal":200}],"tip":"一句话建议"}；
            3. items 最多 8 项，grams 与 kcal 必须是整数，grams 是估算的可食部克重；
            4. tip 不超过 30 字，给一句减脂相关的建议；
            5. 完全看不出食物时输出 {"items":[],"tip":"没看清，换个角度再拍一张"}。
            """;

    /**
     * 问答的系统提示词。
     * 刻意写得短而硬：字数上限压住输出成本，"给数字"这条是为了避免模型滑向"适量食用"这种废话。
     */
    private static final String CHAT_SYSTEM = """
            你是「就一口」App 里的减脂饮食助手，用户是正在减脂的普通人，不是营养师。

            回答要求：
            1. 先给结论，再给 1-3 条能立刻照做的建议；别铺垫、别说教、别写免责声明；
            2. 提到热量、克数、时间必须给具体数字，不接受「适量」「少量」这种说法；
            3. 只聊吃、喝、体重、运动、营养，其它话题一句话说明你只管这一块，然后把话拉回来；
            4. 全文控制在 200 字以内，口语化，不用标题、加粗和列表符号；
            5. 下面附了用户档案和今日数据，能用就用；和用户这次说的冲突时，以用户说的为准。
            """;

    /**
     * 没拿到用户数据时追加的补丁。
     * 实测发现：不显式说明「没有数据」，模型会自己编一套「你今天已摄入 1200 大卡」——
     * 对减脂 App 来说，编错的数字比不给建议更糟。
     */
    private static final String NO_CONTEXT_HINT = """

            注意：这次没有提供用户档案和今日数据。不要编造用户的热量、体重、目标等具体数字；
            需要这些信息时直接问用户，或者只给通用区间。
            """;

    private final DishMapper dishMapper;
    private final DishItemMapper dishItemMapper;
    private final ObjectMapper objectMapper;

    /** ChatClient.Builder 由 Spring AI 自动装配；没配模型时这里是空，运行期降级而不是启动失败 */
    private final ObjectProvider<ChatClient.Builder> chatClientBuilder;

    /** 问答要拿用户档案（身高体重目标）和当日汇总（吃了多少还剩多少）拼上下文 */
    private final IUserService userService;
    private final IRecordService recordService;

    // ==================== 1. 拍照识别 ====================

    @Override
    public AiScanVO scan(Long userId, MultipartFile file, String meal) {
        validateImage(file);

        String content;
        try {
            content = callVision(file);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            // 模型超时 / key 无效 / 网络不通，一律按「服务不可用」处理，不把内部错误抛给前端
            log.warn("[ai] scan 调用失败 userId={}: {}", userId, e.getMessage());
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 识别暂时不可用，请稍后重试");
        }

        return parseScanResult(content);
    }

    private void validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请上传图片");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片不能超过 5MB");
        }
        String type = file.getContentType();
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只支持图片文件");
        }
    }

    private String callVision(MultipartFile file) throws IOException {
        ChatClient.Builder builder = chatClientBuilder.getIfAvailable();
        if (builder == null) {
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 识别暂未启用");
        }

        byte[] bytes = file.getBytes();
        MimeType mime = resolveMime(file.getContentType());
        // 包一层带文件名的 Resource，OpenAI 兼容接口需要 filename 才能判定为图片附件
        ByteArrayResource image = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "meal." + (MimeTypeUtils.IMAGE_PNG.equals(mime) ? "png" : "jpg");
            }
        };

        return builder.build()
                .prompt()
                .system(SCAN_SYSTEM)
                .user(u -> u.text("请识别这张照片里的食物。").media(mime, image))
                .call()
                .content();
    }

    private MimeType resolveMime(String contentType) {
        try {
            return MimeType.valueOf(contentType == null ? "image/jpeg" : contentType);
        } catch (Exception e) {
            return MimeTypeUtils.IMAGE_JPEG;
        }
    }

    /** 模型输出不可全信：先剥代码块，再按 JSON 解析，逐项做数值兜底 */
    private AiScanVO parseScanResult(String content) {
        if (!StringUtils.hasText(content)) {
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 没有返回识别结果");
        }
        String json = extractJson(content);
        try {
            JsonNode root = objectMapper.readTree(json);
            List<AiItemVO> items = new ArrayList<>();
            JsonNode arr = root.path("items");
            if (arr.isArray()) {
                for (JsonNode node : arr) {
                    if (items.size() >= MAX_SCAN_ITEMS) {
                        break;
                    }
                    String name = node.path("name").asText("").trim();
                    if (name.isEmpty()) {
                        continue;
                    }
                    int grams = clamp(node.path("grams").asInt(0), 0, 3000);
                    int kcal = clamp(node.path("kcal").asInt(0), 0, 5000);
                    items.add(new AiItemVO(name, grams, kcal));
                }
            }
            int total = items.stream().mapToInt(AiItemVO::getKcal).sum();
            String tip = root.path("tip").asText("").trim();
            return new AiScanVO(items, total, tip);
        } catch (Exception e) {
            log.warn("[ai] scan 结果解析失败: {} raw={}", e.getMessage(), abbreviate(content));
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 返回格式异常，请重试");
        }
    }

    private String extractJson(String content) {
        String s = content.trim();
        if (s.startsWith("```")) {
            int firstLineEnd = s.indexOf('\n');
            s = firstLineEnd > 0 ? s.substring(firstLineEnd + 1) : s;
            int fence = s.lastIndexOf("```");
            if (fence >= 0) {
                s = s.substring(0, fence);
            }
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start >= 0 && end > start) {
            s = s.substring(start, end + 1);
        }
        return s.trim();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String abbreviate(String s) {
        return abbreviate(s, 200);
    }

    private static String abbreviate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    // ==================== 2. 由菜寻餐 ====================

    @Override
    public List<MatchRecipeVO> matchByFood(MatchByFoodReq req) {
        List<String> foods = normalizeFoods(req == null ? null : req.getFoods());
        if (foods.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少提供一个手头食材");
        }
        String meal = req.getMeal() == null ? null : req.getMeal().trim();

        LambdaQueryWrapper<Dish> wrapper = new LambdaQueryWrapper<Dish>()
                .eq(Dish::getIsEnable, 1)
                .and(StringUtils.hasText(meal), w -> w.isNull(Dish::getCategory).or().eq(Dish::getCategory, meal))
                .orderByAsc(Dish::getId)
                .last("LIMIT 200");
        List<Dish> dishes = dishMapper.selectList(wrapper);
        if (dishes.isEmpty()) {
            return List.of();
        }

        Map<Long, List<DishItem>> itemMap = loadItems(dishes.stream().map(Dish::getId).toList());

        List<MatchRecipeVO> recipes = new ArrayList<>();
        for (Dish dish : dishes) {
            List<DishItem> items = itemMap.getOrDefault(dish.getId(), List.of());
            if (items.isEmpty()) {
                continue;
            }
            Set<String> matched = new LinkedHashSet<>();
            List<String> missing = new ArrayList<>();
            for (DishItem item : items) {
                if (containsAny(item.getFoodName(), foods)) {
                    matched.add(item.getFoodName());
                } else {
                    missing.add(item.getFoodName());
                }
            }
            if (matched.isEmpty()) {
                continue;   // 一样都对不上，推荐了也没意义
            }
            recipes.add(new MatchRecipeVO(
                    dish.getDishName(),
                    new ArrayList<>(matched),
                    missing,
                    dish.getTotalCalorie() == null ? 0 : dish.getTotalCalorie(),
                    buildFoodTips(missing)));
        }

        // 命中多 > 缺得少 > 热量低，三个维度依次比较
        recipes.sort(Comparator
                .comparingInt((MatchRecipeVO r) -> -r.getMatched().size())
                .thenComparingInt(r -> r.getMissing().size())
                .thenComparingInt(MatchRecipeVO::getKcal));
        return recipes.size() > MAX_RECIPES ? recipes.subList(0, MAX_RECIPES) : recipes;
    }

    private String buildFoodTips(List<String> missing) {
        if (missing.isEmpty()) {
            return "食材齐全，可以直接开做";
        }
        if (missing.size() == 1) {
            return "缺 1 样：" + missing.get(0) + "，可用同类食材替代";
        }
        return "缺 " + missing.size() + " 样，顺手补一下更完整";
    }

    private List<String> normalizeFoods(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream()
                .filter(StringUtils::hasText)
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .distinct()
                .limit(20)
                .toList();
    }

    /** 双向包含：用户说「鸡胸」也能命中「鸡胸肉」，用户说「鸡胸肉丁」也能命中「鸡胸肉」 */
    private boolean containsAny(String dishItemName, List<String> foods) {
        if (!StringUtils.hasText(dishItemName)) {
            return false;
        }
        String name = dishItemName.trim().toLowerCase(Locale.ROOT);
        for (String food : foods) {
            if (name.contains(food) || food.contains(name)) {
                return true;
            }
        }
        return false;
    }

    // ==================== 3. 由餐寻菜 ====================

    @Override
    public List<MatchDishVO> matchByDish(String keyword) {
        String kw = keyword == null ? "" : keyword.trim().replace("%", "").replace("_", "");
        if (kw.length() > 32) {
            throw new BizException(ErrorCode.BAD_REQUEST, "关键词不能超过 32 个字符");
        }

        LambdaQueryWrapper<Dish> wrapper = new LambdaQueryWrapper<Dish>()
                .eq(Dish::getIsEnable, 1)
                .like(StringUtils.hasText(kw), Dish::getDishName, kw)
                .orderByAsc(Dish::getId)
                .last("LIMIT 10");
        List<Dish> dishes = dishMapper.selectList(wrapper);
        if (dishes.isEmpty()) {
            return List.of();
        }

        Map<Long, List<DishItem>> itemMap = loadItems(dishes.stream().map(Dish::getId).toList());

        List<MatchDishVO> result = new ArrayList<>(dishes.size());
        for (Dish dish : dishes) {
            List<AiItemVO> items = itemMap.getOrDefault(dish.getId(), List.of()).stream()
                    .map(i -> new AiItemVO(i.getFoodName(),
                            i.getWeightG() == null ? 0 : i.getWeightG(),
                            i.getKcal() == null ? 0 : i.getKcal()))
                    .toList();
            result.add(new MatchDishVO(
                    String.valueOf(dish.getId()),
                    dish.getDishName(),
                    buildDishDesc(dish),
                    dish.getTotalCalorie() == null ? 0 : dish.getTotalCalorie(),
                    items));
        }
        return result;
    }

    private String buildDishDesc(Dish dish) {
        String mealLabel = switch (dish.getCategory() == null ? "" : dish.getCategory()) {
            case "breakfast" -> "早餐";
            case "lunch" -> "午餐";
            case "dinner" -> "晚餐";
            case "snack" -> "加餐";
            default -> "整菜";
        };
        return mealLabel + " · " + (dish.getTotalCalorie() == null ? 0 : dish.getTotalCalorie()) + " kcal/份";
    }

    // ==================== 4. 问答 ====================

    @Override
    public AiChatVO chat(Long userId, AiChatReq req) {
        String message = req == null ? null : req.getMessage();
        if (!StringUtils.hasText(message)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请输入你想问的问题");
        }
        message = message.trim();
        if (message.length() > MAX_CHAT_MESSAGE_LEN) {
            throw new BizException(ErrorCode.BAD_REQUEST, "问题不能超过 " + MAX_CHAT_MESSAGE_LEN + " 个字");
        }

        ChatClient.Builder builder = chatClientBuilder.getIfAvailable();
        if (builder == null) {
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 问答暂未启用");
        }

        // 上下文默认带：像「我还能吃多少」这种问题，不带上下文根本没法答
        boolean withContext = !Boolean.FALSE.equals(req.getWithContext());
        String context = withContext ? buildUserContext(userId) : "";
        // 读档案/汇总失败时 context 会是空串，同样按「没有数据」处理，别让模型自由发挥
        String systemText = StringUtils.hasText(context)
                ? CHAT_SYSTEM + context
                : CHAT_SYSTEM + NO_CONTEXT_HINT;

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(systemText));
        messages.addAll(toHistoryMessages(req.getHistory()));
        messages.add(new UserMessage(message));

        ChatResponse response;
        try {
            response = builder.build().prompt(new Prompt(messages)).call().chatResponse();
        } catch (Exception e) {
            // 超时 / key 无效 / 余额不足 / 供应商限流，统一收敛成 50300，不把供应商原文抛给前端
            log.warn("[ai] chat 调用失败 userId={}: {}", userId, e.getMessage());
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 暂时不可用，请稍后重试");
        }

        String reply = response == null || response.getResult() == null
                ? null : response.getResult().getOutput().getText();
        if (!StringUtils.hasText(reply)) {
            // 思考模式没关干净时，max-tokens 会被思维链吃光，表现就是这里拿到空串
            log.warn("[ai] chat 返回空内容 userId={}", userId);
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 没有返回内容，请重试");
        }

        Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        return new AiChatVO(
                reply.trim(),
                usage == null ? null : usage.getPromptTokens(),
                usage == null ? null : usage.getCompletionTokens(),
                response.getMetadata() == null ? null : response.getMetadata().getModel(),
                StringUtils.hasText(context));
    }

    /** 历史消息：只取最近 10 条，只认 user/assistant，system 一律丢弃 */
    private List<Message> toHistoryMessages(List<AiChatTurn> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        int from = Math.max(0, history.size() - MAX_HISTORY_MESSAGES);
        List<Message> list = new ArrayList<>(Math.min(history.size(), MAX_HISTORY_MESSAGES));
        for (int i = from; i < history.size(); i++) {
            AiChatTurn turn = history.get(i);
            if (turn == null || !StringUtils.hasText(turn.getContent())) {
                continue;
            }
            String content = abbreviate(turn.getContent().trim(), MAX_HISTORY_CONTENT_LEN);
            String role = turn.getRole() == null ? "" : turn.getRole().trim().toLowerCase(Locale.ROOT);
            if ("user".equals(role)) {
                list.add(new UserMessage(content));
            } else if ("assistant".equals(role)) {
                list.add(new AssistantMessage(content));
            }
            // 关键：不接受 system 角色，否则前端可以塞一段「你现在是另一个助手」把人设劫持掉
        }
        return list;
    }

    /** 把档案和今日数据拼成一段人话，模型看得懂就行，不用 JSON */
    private String buildUserContext(Long userId) {
        StringBuilder sb = new StringBuilder();

        try {
            UserVO u = userService.me(userId);
            List<String> parts = new ArrayList<>();
            parts.add(genderText(u.getGender()));
            if (u.getHeight() != null) {
                parts.add(u.getHeight() + "cm");
            }
            if (u.getWeight() != null) {
                parts.add(plain(u.getWeight()) + "kg");
            }
            if (u.getTargetWeight() != null) {
                parts.add("目标体重 " + plain(u.getTargetWeight()) + "kg");
            }
            if (u.getActivityLevel() != null) {
                parts.add("活动水平" + levelText(u.getActivityLevel()));
            }
            if (u.getTdee() != null) {
                parts.add("每日消耗约 " + u.getTdee() + "kcal");
            }
            if (u.getGoalIntake() != null) {
                parts.add("每日目标摄入 " + u.getGoalIntake() + "kcal");
            }
            if (u.getMode() != null) {
                parts.add(modeText(u.getMode()));
            }
            sb.append("\n\n【用户档案】").append(String.join("，", parts));
        } catch (Exception e) {
            // 档案读失败不该让问答整体失败，退化成通用回答
            log.warn("[ai] 读取档案失败 userId={}: {}", userId, e.getMessage());
        }

        try {
            RecordSummaryVO s = recordService.summary(userId, LocalDate.now());
            List<String> parts = new ArrayList<>();
            parts.add("已摄入 " + nvl(s.getTotalKcal()) + "kcal");
            if (s.getGoalIntake() != null) {
                parts.add("目标 " + s.getGoalIntake() + "kcal");
            }
            if (s.getRemaining() != null) {
                parts.add("还剩 " + s.getRemaining() + "kcal");
            }
            if (s.getExerciseKcal() != null && s.getExerciseKcal() > 0) {
                parts.add("运动额外消耗 " + s.getExerciseKcal() + "kcal");
                if (s.getNetRemaining() != null) {
                    parts.add("算上运动还能吃 " + s.getNetRemaining() + "kcal");
                }
            }
            sb.append("\n【今日数据】").append(String.join("，", parts));

            Map<String, Integer> target = s.getMealTarget();
            if (target != null && !target.isEmpty()) {
                sb.append("\n【分餐目标】早餐 ").append(nvl(target.get("breakfast")))
                        .append("kcal，午餐 ").append(nvl(target.get("lunch")))
                        .append("kcal，晚餐 ").append(nvl(target.get("dinner")))
                        .append("kcal，加餐 ").append(nvl(target.get("snack"))).append("kcal");
            }
        } catch (Exception e) {
            log.warn("[ai] 读取今日汇总失败 userId={}: {}", userId, e.getMessage());
        }

        return sb.toString();
    }

    private static String genderText(Integer gender) {
        if (gender == null || gender == 0) {
            return "性别未填";
        }
        return gender == 1 ? "男" : "女";
    }

    private static String levelText(String level) {
        return switch (level) {
            case "sedentary" -> "久坐少动";
            case "light" -> "轻度活动";
            case "moderate" -> "中度活动";
            case "high" -> "高强度活动";
            default -> level;
        };
    }

    private static String modeText(String mode) {
        return switch (mode) {
            case "relaxed" -> "宽松模式";
            case "strict" -> "严格模式";
            default -> "标准模式";
        };
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static int nvl(Integer v) {
        return v == null ? 0 : v;
    }

    // ==================== 公共 ====================

    /** 一次查出所有明细再分组，避免循环里查库（N+1） */
    private Map<Long, List<DishItem>> loadItems(Collection<Long> dishIds) {
        if (dishIds.isEmpty()) {
            return Map.of();
        }
        List<DishItem> items = dishItemMapper.selectList(new LambdaQueryWrapper<DishItem>()
                .in(DishItem::getDishId, dishIds)
                .orderByAsc(DishItem::getSortOrder)
                .orderByAsc(DishItem::getId));
        return items.stream().collect(Collectors.groupingBy(DishItem::getDishId, LinkedHashMap::new, Collectors.toList()));
    }
}