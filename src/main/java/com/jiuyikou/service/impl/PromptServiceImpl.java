package com.jiuyikou.service.impl;

import com.jiuyikou.dto.BodyLogVO;
import com.jiuyikou.dto.BodyPointVO;
import com.jiuyikou.dto.PromptVO;
import com.jiuyikou.dto.RecordSummaryVO;
import com.jiuyikou.dto.UserVO;
import com.jiuyikou.service.IBodyService;
import com.jiuyikou.service.IPromptService;
import com.jiuyikou.service.IRecordService;
import com.jiuyikou.service.IUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 提示词实现（v1 规则版）
 *
 * 为什么不直接上大模型：
 * 1. 这个功能的定位是「渐进增强」——页面缺了它照样能用，为了几句话付 token 成本不划算；
 * 2. 规则版是确定性的，同样的数据永远给同样的建议，用户不会觉得 AI 在胡说；
 * 3. 接口形状先按最终形态定（scenes map），以后把内部实现换成模型调用，前端一行都不用改。
 *
 * 文案风格由用户档案的 mode 驱动：relaxed 鼓励 / standard 量化 / strict 紧盯缺口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PromptServiceImpl implements IPromptService {

    /** 一次最多取 6 个场景，避免被刷 */
    private static final int MAX_SCENES = 6;

    private final IUserService userService;
    private final IRecordService recordService;
    private final IBodyService bodyService;

    @Override
    public PromptVO prompts(Long userId, String scenes) {
        List<String> wanted = parseScenes(scenes);
        if (wanted.isEmpty()) {
            return new PromptVO(Map.of());
        }

        UserVO user = userService.me(userId);
        String mode = user.getMode() == null ? "standard" : user.getMode();
        RecordSummaryVO summary = recordService.summary(userId, null);

        Map<String, String> result = new LinkedHashMap<>();
        for (String scene : wanted) {
            String text = build(scene, mode, summary, user);
            if (text != null && !text.isBlank()) {
                result.put(scene, text);
            }
        }
        return new PromptVO(result);
    }

    private List<String> parseScenes(String scenes) {
        if (scenes == null || scenes.isBlank()) {
            return List.of();
        }
        return Arrays.stream(scenes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .limit(MAX_SCENES)
                .toList();
    }

    private String build(String scene, String mode, RecordSummaryVO summary, UserVO user) {
        int intake = summary.getTotalKcal() == null ? 0 : summary.getTotalKcal();
        int goal = summary.getGoalIntake() == null ? 0 : summary.getGoalIntake();
        int left = Math.max(goal - intake, 0);

        return switch (scene) {
            case "home" -> homeTip(mode, intake, goal, left);
            case "record" -> recordTip(mode, intake, goal, left);
            case "trend" -> trendTip(mode, user);
            case "body" -> "每天固定时间称重（建议早起空腹），比一天称三次更能看出趋势。";
            case "scan" -> "拍照时尽量俯拍、光线充足，遮挡少的照片识别更准。";
            case "match" -> "搭配结果里的「缺」是可以替代的，不必为了凑食材专门去买。";
            case "shopping" -> "买完记得打勾，清单会一直留在这儿，下次可以直接复用。";
            case "profile" -> "补齐身高、体重、活动量，TDEE 和目标摄入才会准确。";
            default -> null;
        };
    }

    private String homeTip(String mode, int intake, int goal, int left) {
        if (goal <= 0) {
            return "还没有设置目标摄入，去「我的」补一下档案，才能算出今天还能吃多少。";
        }
        return switch (mode) {
            case "relaxed" -> String.format("今天已经吃了 %d kcal，还有 %d kcal 的空间，不用太紧张，均衡一点就好。", intake, left);
            case "strict" -> String.format("严格模式：已摄入 %d kcal，仅剩 %d kcal，晚餐请控制在 %d kcal 内。",
                    intake, left, Math.min(left, 500));
            default -> String.format("今天已摄入 %d kcal，还可吃 %d kcal，晚餐建议蛋白质 + 蔬菜。", intake, left);
        };
    }

    private String recordTip(String mode, int intake, int goal, int left) {
        if (goal <= 0) {
            return "记录本身就是进步，先把今天吃掉的写下来。";
        }
        return switch (mode) {
            case "relaxed" -> "记录不用追求完美，想起来就补一条，比什么都不记强。";
            case "strict" -> String.format("严格模式：目标 %d kcal，已用 %d kcal，超出即记录，别等明天补。", goal, intake);
            default -> String.format("今日目标 %d kcal，已用 %d kcal，剩余 %d kcal。", goal, intake, left);
        };
    }

    private String trendTip(String mode, UserVO user) {
        try {
            BodyLogVO log = bodyService.list(user.getId(), 7);
            List<BodyPointVO> list = log.getList();
            if (list == null || list.size() < 2) {
                return "体重数据还太少，坚持打卡一周就能看出趋势了。";
            }
            BigDecimal first = list.get(0).getWeight();
            BigDecimal last = list.get(list.size() - 1).getWeight();
            BigDecimal delta = last.subtract(first);
            String sign = delta.signum() < 0 ? "下降" : (delta.signum() == 0 ? "持平" : "上升");
            return String.format("近 7 天体重%s %s kg，%s。",
                    sign, delta.abs().stripTrailingZeros().toPlainString(),
                    "strict".equals(mode) ? "严格模式：盯住这条线，别让它翘起来" : "波动是正常的，看周平均更准");
        } catch (Exception e) {
            // 提示词属于增强功能，取不到数据就静默返回空，不能让整个接口挂掉
            log.warn("[prompt] trend 文案生成失败: {}", e.getMessage());
            return null;
        }
    }
}