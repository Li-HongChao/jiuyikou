package com.jiuyikou.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.common.ImageCompressor;
import com.jiuyikou.dto.AiChatReq;
import com.jiuyikou.dto.AiChatTurn;
import com.jiuyikou.dto.AiChatVO;
import com.jiuyikou.dto.AiItemVO;
import com.jiuyikou.dto.AiScanVO;
import com.jiuyikou.dto.MatchByFoodReq;
import com.jiuyikou.dto.MatchDishVO;
import com.jiuyikou.dto.MatchRecipeVO;
import com.jiuyikou.dto.RecordSummaryVO;
import com.jiuyikou.dto.ScanVerdictVO;
import com.jiuyikou.dto.UserVO;
import com.jiuyikou.entity.Dish;
import com.jiuyikou.entity.DishItem;
import com.jiuyikou.entity.Food;
import com.jiuyikou.mapper.DishItemMapper;
import com.jiuyikou.mapper.DishMapper;
import com.jiuyikou.mapper.FoodMapper;
import com.jiuyikou.service.IAiService;
import com.jiuyikou.service.IRecordService;
import com.jiuyikou.service.IUserService;
import com.jiuyikou.service.StorageService;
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
            5. 完全看不出食物时输出 {"items":[],"tip":"没看清，换个角度再拍一张"}；
            6. 只做「识别 + 估克重」，不要判断能不能吃、不要给总热量、不要输出建议性结论——合计与结论由程序算。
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
            5. 下面附了用户档案和今日数据，能用就用；和用户这次说的冲突时，以用户说的为准；
            6. 问「还能吃多少」「今天吃了多少」时，直接照抄【今日数据】里的数字，不要自己加减或估算；数据里没有的就说没有。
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
    private final FoodMapper foodMapper;
    private final ObjectMapper objectMapper;

    /** ChatClient.Builder 由 Spring AI 自动装配；没配模型时这里是空，运行期降级而不是启动失败 */
    private final ObjectProvider<ChatClient.Builder> chatClientBuilder;

    /** 问答要拿用户档案（身高体重目标）和当日汇总（吃了多少还剩多少）拼上下文 */
    private final IUserService userService;
    private final IRecordService recordService;

    /** 图床：没配密钥时 enabled()=false，上传整段跳过，识别不受影响 */
    private final StorageService storageService;

    // ==================== 1. 拍照识别 ====================

    @Override
    public AiScanVO scan(Long userId, MultipartFile file, String meal, String note) {
        // 类型按文件头判断，返回真实 MIME，后面直接喂给模型
        MimeType mime = validateImage(file);

        byte[] raw;
        try {
            raw = file.getBytes();
        } catch (IOException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片读取失败，请重试");
        }

        // 先压一遍：手机原图动辄 3MB，弱网上传十几秒；同一份字节既喂模型又存图床，不搞两套图
        byte[] imageBytes = raw;
        MimeType imageMime = mime;
        try {
            ImageCompressor.Result compressed = ImageCompressor.compress(raw);
            imageBytes = compressed.data();
            imageMime = MimeTypeUtils.IMAGE_JPEG;
            log.info("[ai] 图片压缩 userId={} {}KB -> {}KB {}x{}", userId,
                    raw.length / 1024, imageBytes.length / 1024,
                    compressed.width(), compressed.height());
        } catch (Exception e) {
            // WebP 这类 ImageIO 没解码器的格式压不了：退回原图，识别先保住
            log.warn("[ai] 图片压缩失败，回退原图 userId={}: {}", userId, e.getMessage());
        }

        String content;
        try {
            content = callVision(imageBytes, imageMime, note);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            // 模型超时 / key 无效 / 网络不通，一律按「服务不可用」处理，不把内部错误抛给前端
            log.warn("[ai] scan 调用失败 userId={}: {}", userId, e.getMessage());
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 识别暂时不可用，请稍后重试");
        }

        AiScanVO vo = parseScanResult(content);
        // 模型只负责「是什么、多少克」；热量优先用食材库的每 100g 数据重算，匹配不上才认模型估值
        enrichWithFoodLibrary(userId, vo.getItems());

        // 合计必须在 enrich 之后重算，否则用的是模型自己加的数
        int total = vo.getItems().stream()
                .mapToInt(i -> i.getKcal() == null ? 0 : i.getKcal())
                .sum();
        vo.setTotal(total);
        // 没识别出食物就不给结论：否则会输出「这顿 0 kcal，还能吃 1920」这种误导
        vo.setVerdict(vo.getItems().isEmpty() ? null : buildVerdict(userId, total));
        // 图床没配或上传失败时返回 null，识别结果照常给
        vo.setImageUrl(storageService.uploadMeal(userId, imageBytes));
        return vo;
    }

    /**
     * 校验并返回真实图片类型。
     *
     * 不信任 Content-Type：实测小程序/命令行上传常把图片声明成 application/octet-stream，
     * 按声明判断会把正常图片挡在门外；反过来，改扩展名冒充图片又能绕过去。
     * 所以按文件头魔数判断，长度上限另外卡。
     */
    private MimeType validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请上传图片");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片不能超过 5MB");
        }
        MimeType mime;
        try {
            mime = sniffImage(file);
        } catch (IOException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片读取失败，请重新上传");
        }
        if (mime == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只支持 JPG / PNG / GIF / WebP 图片");
        }
        return mime;
    }

    /** 按文件头判断图片类型，认不出返回 null */
    private MimeType sniffImage(MultipartFile file) throws IOException {
        byte[] head = new byte[12];
        int n;
        try (var in = file.getInputStream()) {
            n = in.read(head);
        }
        if (n < 4) {
            return null;
        }
        if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) {
            return MimeTypeUtils.IMAGE_JPEG;
        }
        if ((head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G') {
            return MimeTypeUtils.IMAGE_PNG;
        }
        if (head[0] == 'G' && head[1] == 'I' && head[2] == 'F' && head[3] == '8') {
            return MimeTypeUtils.IMAGE_GIF;
        }
        if (head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && n >= 12 && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P') {
            return new MimeType("image", "webp");
        }
        return null;
    }

    private String callVision(byte[] bytes, MimeType mime, String note) {
        ChatClient.Builder builder = chatClientBuilder.getIfAvailable();
        if (builder == null) {
            throw new BizException(ErrorCode.AI_UNAVAILABLE, "AI 识别暂未启用");
        }

        // 包一层带文件名的 Resource，OpenAI 兼容接口需要 filename 才能判定为图片附件
        ByteArrayResource image = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "meal." + (MimeTypeUtils.IMAGE_PNG.equals(mime) ? "png" : "jpg");
            }
        };

        // 用户补充的图外信息（比如「每格 120ml」）能显著提高克重估算，拼在正文里，别塞系统提示词
        String text = StringUtils.hasText(note)
                ? "请识别这张照片里的食物。用户补充：" + abbreviate(note.trim(), 200)
                : "请识别这张照片里的食物。";

        ChatResponse response;
        try {
            response = visionCall(builder, text, mime, image);
        } catch (RuntimeException first) {
            // Connection reset / 读超时这类抖动在长连接上不罕见，一次失败就抛 50300 等于让用户白拍一张。
            // 只对"像网络问题"的异常重试：401、余额不足、内容审核拒绝重试也没用，只会再烧一次钱。
            if (!isRetryable(first)) {
                throw first;
            }
            log.warn("[ai] scan 首次调用失败（{}），600ms 后重试一次", rootMessage(first));
            sleepQuietly(600);
            response = visionCall(builder, text, mime, image);
        }

        Usage usage = response == null || response.getMetadata() == null ? null : response.getMetadata().getUsage();
        if (usage != null) {
            // 记下这次识别烧了多少 token：压缩到底省了多少，看这条日志就能算
            log.info("[ai] scan 用量 pt={} ct={} bytes={}",
                    usage.getPromptTokens(), usage.getCompletionTokens(), bytes.length);
        }
        return response == null || response.getResult() == null
                ? null : response.getResult().getOutput().getText();
    }

    /** 真正发请求的那一步，抽出来是为了让重试看着干净 */
    private ChatResponse visionCall(ChatClient.Builder builder, String text, MimeType mime, ByteArrayResource image) {
        return builder.build()
                .prompt()
                .system(SCAN_SYSTEM)
                .user(u -> u.text(text).media(mime, image))
                .call()
                .chatResponse();
    }

    /**
     * 判断异常值不值得重试。
     *
     * 判定依据是"链路断"而不是"业务错"：沿 cause 链往下找 IOException，
     * 或消息里出现 connection reset / timed out / i/o error。
     * 401、402（余额）、429（限流）、400（内容审核拒绝）都是 NonTransient 语义错误，
     * 重试只会多花一次钱，必须原样抛出去。
     */
    private boolean isRetryable(Throwable t) {
        for (Throwable c = t; c != null && c != c.getCause(); c = c.getCause()) {
            if (c instanceof IOException) {
                return true;
            }
            String m = c.getMessage();
            if (m != null) {
                String lower = m.toLowerCase();
                if (lower.contains("connection reset") || lower.contains("timed out")
                        || lower.contains("timeout") || lower.contains("i/o error")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 取最内层的异常消息：外层通常是 Spring 的包装类名，对排查没意义 */
    private String rootMessage(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null && c.getCause() != c) {
            c = c.getCause();
        }
        String m = c.getMessage();
        return m == null ? c.getClass().getSimpleName() : abbreviate(m, 160);
    }

    private void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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

    // ==================== 拍照识别：库匹配 + 结论 ====================

    /**
     * 用食材库重算热量。
     *
     * 只匹配「公共食材 + 当前用户自己的个人食材」，绝不查别人的个人食材——
     * 否则别人私有的食物名会通过识别结果泄露出去（横向越权）。
     */
    private void enrichWithFoodLibrary(Long userId, List<AiItemVO> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        List<Food> candidates = loadCandidateFoods(userId);
        for (AiItemVO item : items) {
            Food food = bestMatch(item.getName(), candidates);
            if (food == null || food.getKcalPer100g() == null) {
                // 库里没有这种食物，退回模型估值，标记来源让前端可以提示「这条是估算」
                item.setKcalSource("ai");
                continue;
            }
            int grams = item.getGrams() == null ? 0 : item.getGrams();
            // 模型给的是毛重，中国食物成分表的热量按「每 100g 可食部」算，中间要过一道可食部系数
            BigDecimal ratio = food.getEdibleRatio() == null ? BigDecimal.ONE : food.getEdibleRatio();
            int kcal = (int) Math.round(food.getKcalPer100g() * grams * ratio.doubleValue() / 100.0);
            item.setKcal(clamp(kcal, 0, 5000));
            item.setKcalSource("db");
            // 匹配到的那条食材直接把 id 透出去，前端拿它就能提交记录，不用再按名字猜一次
            item.setFoodId(food.getId());
        }
    }

    private List<Food> loadCandidateFoods(Long userId) {
        try {
            return foodMapper.selectList(new LambdaQueryWrapper<Food>()
                    .eq(Food::getIsEnable, 1)
                    .and(w -> w.eq(Food::getIsPersonal, 0)
                            .or(o -> o.eq(Food::getIsPersonal, 1).eq(Food::getOwnerUserId, userId)))
                    .last("LIMIT 1000"));
        } catch (Exception e) {
            log.warn("[ai] 加载食材库失败 userId={}: {}", userId, e.getMessage());
            return List.of();
        }
    }

    /** 名字越接近越优先：双向包含，长度差最小的胜出 */
    private Food bestMatch(String rawName, List<Food> candidates) {
        if (candidates.isEmpty() || !StringUtils.hasText(rawName)) {
            return null;
        }
        String name = normalize(rawName);
        if (name.length() < 2) {
            return null;
        }
        Food best = null;
        int bestDiff = Integer.MAX_VALUE;
        for (Food food : candidates) {
            String foodName = normalize(food.getFoodName());
            // 单字名（米、油、肉）不参与包含匹配，否则「鸡胸肉」会被「肉」抢走
            if (foodName.length() < 2) {
                continue;
            }
            if (!name.equals(foodName) && !name.contains(foodName) && !foodName.contains(name)) {
                continue;
            }
            int diff = Math.abs(foodName.length() - name.length());
            if (diff < bestDiff) {
                bestDiff = diff;
                best = food;
            }
        }
        return best;
    }

    /** 去掉括号注释和空白：鸡胸肉（生） → 鸡胸肉 */
    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("[（(][^）)]*[）)]", "").replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    /**
     * 「这顿能不能吃」由规则算，不让模型判断。
     * 判据是识别总热量 vs 今日剩余额度，剩余额度每次实时查库，不接受前端传入。
     */
    private ScanVerdictVO buildVerdict(Long userId, int total) {
        try {
            RecordSummaryVO s = recordService.summary(userId, LocalDate.now());
            Integer goal = s.getGoalIntake();
            if (goal == null) {
                return new ScanVerdictVO("unknown", null, null,
                        "还没设置每日目标摄入，先完善档案；这次只给你算热量");
            }
            int remaining = s.getRemaining() == null ? goal : s.getRemaining();
            int after = remaining - total;

            if (remaining <= 0) {
                return new ScanVerdictVO("over", remaining, after,
                        "今天已经超出目标 " + Math.abs(remaining) + " kcal，这顿建议只吃一半，或者换成清淡的");
            }
            if (total <= remaining * 0.8) {
                return new ScanVerdictVO("ok", remaining, after,
                        "这顿 " + total + " kcal，吃完还剩 " + after + " kcal，晚餐正常吃就行");
            }
            if (total <= remaining) {
                return new ScanVerdictVO("tight", remaining, after,
                        "这顿 " + total + " kcal，吃完只剩 " + after + " kcal，主食减三分之一更稳");
            }
            return new ScanVerdictVO("over", remaining, after,
                    "这顿 " + total + " kcal，比今天剩下的 " + remaining + " kcal 还多 "
                            + (total - remaining) + " kcal，建议减量或换清淡的");
        } catch (Exception e) {
            // 结论算不出来不影响识别本身，返回 null，前端只展示热量
            log.warn("[ai] 计算识别结论失败 userId={}: {}", userId, e.getMessage());
            return null;
        }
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
                // 菜品库已扩到 270+ 道，原来 200 的窗口会把后面的菜永久漏掉，
                // 这里放到 1000 兜住全库，真正的排序在内存里按命中数做
                .last("LIMIT 1000");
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
            // 菜品明细的 foodId 本来就存在 t_dish_item 里（做菜谱时按食材库录的），顺手带出去，
            // 前端「记入」时可以直接提交，不用再按菜名反查一次
            List<AiItemVO> items = new ArrayList<>();
            for (DishItem i : itemMap.getOrDefault(dish.getId(), List.of())) {
                AiItemVO vo = new AiItemVO(i.getFoodName(),
                        i.getWeightG() == null ? 0 : i.getWeightG(),
                        i.getKcal() == null ? 0 : i.getKcal());
                vo.setFoodId(i.getFoodId());
                vo.setUnitDesc(i.getUnitDesc());
                vo.setWeightSource(i.getWeightSource());
                vo.setKcalStatus(i.getKcalStatus());
                vo.setEstKcal(i.getEstKcal());
                items.add(vo);
            }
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