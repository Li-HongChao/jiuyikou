package com.jiuyikou.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.dto.AiItemVO;
import com.jiuyikou.dto.AiScanVO;
import com.jiuyikou.dto.MatchByFoodReq;
import com.jiuyikou.dto.MatchDishVO;
import com.jiuyikou.dto.MatchRecipeVO;
import com.jiuyikou.entity.Dish;
import com.jiuyikou.entity.DishItem;
import com.jiuyikou.mapper.DishItemMapper;
import com.jiuyikou.mapper.DishMapper;
import com.jiuyikou.service.IAiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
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

    private static final String SCAN_SYSTEM = """
            你是减脂餐营养估算助手。用户会发一张餐食照片，你要识别其中可食用的食材并估算热量。
            硬性要求：
            1. 只输出 JSON，不要任何解释文字，不要 markdown 代码块；
            2. 输出格式固定为 {"items":[{"name":"鸡胸肉","grams":150,"kcal":200}],"tip":"一句话建议"}；
            3. items 最多 8 项，grams 与 kcal 必须是整数，grams 是估算的可食部克重；
            4. tip 不超过 30 字，给一句减脂相关的建议；
            5. 完全看不出食物时输出 {"items":[],"tip":"没看清，换个角度再拍一张"}。
            """;

    private final DishMapper dishMapper;
    private final DishItemMapper dishItemMapper;
    private final ObjectMapper objectMapper;

    /** ChatClient.Builder 由 Spring AI 自动装配；没配模型时这里是空，运行期降级而不是启动失败 */
    private final ObjectProvider<ChatClient.Builder> chatClientBuilder;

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
        return s.length() <= 200 ? s : s.substring(0, 200) + "...";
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