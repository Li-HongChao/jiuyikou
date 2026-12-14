package com.jiuyikou.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.dto.RecordCreateReq;
import com.jiuyikou.dto.RecordSummaryVO;
import com.jiuyikou.dto.RecordUpdateReq;
import com.jiuyikou.dto.RecordVO;
import com.jiuyikou.entity.DietItem;
import com.jiuyikou.entity.DietRecord;
import com.jiuyikou.entity.Food;
import com.jiuyikou.entity.SportRecord;
import com.jiuyikou.entity.User;
import com.jiuyikou.mapper.DietItemMapper;
import com.jiuyikou.mapper.DietRecordMapper;
import com.jiuyikou.mapper.FoodMapper;
import com.jiuyikou.mapper.SportRecordMapper;
import com.jiuyikou.mapper.UserMapper;
import com.jiuyikou.service.IRecordService;
import com.jiuyikou.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 饮食记录实现（软需 4.2 / 4.5）
 *
 * 功能要点：
 * 1. 一条记录 = 用户 + 日期 + 餐次 + 明细列表；
 * 2. 明细热量由后端按「食材库 kcal/100g × 克重」实时计算，前端只传 foodId + weightG；
 * 3. 个人食材只有归属用户可引用，引用他人个人食材返回 400；
 * 4. 编辑为整条替换（改主记录 + 删旧明细 + 插新明细），日期不可改；
 * 5. 删除为逻辑删除（is_deleted = 1）；
 * 6. 汇总实时聚合，不做日统计表，天然满足「全量重算」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecordServiceImpl implements IRecordService {

    /** 允许的餐次 */
    private static final Set<String> MEAL_TYPES = Set.of("breakfast", "lunch", "dinner", "snack");

    /** 允许的加餐子标签 */
    private static final Set<String> SNACK_TAGS = Set.of("snack", "fruit", "drink");

    /** 分餐目标基准（2100kcal 场景下的经验值），实际按 goalIntake 等比缩放 */
    private static final int BASE_MEAL_TOTAL;
    private static final Map<String, Integer> BASE_MEAL_TARGET;

    static {
        Map<String, Integer> base = new LinkedHashMap<>();
        base.put("breakfast", 500);
        base.put("lunch", 700);
        base.put("dinner", 600);
        base.put("snack", 300);
        BASE_MEAL_TARGET = java.util.Collections.unmodifiableMap(base);
        // 基准总量由基准表自己求和：500+700+600+300=2100。
        // 之前这里写死 1800，与基准表不同步，导致缩放系数偏大、误差全砸到午餐上（实测 goalIntake=1839 时午餐只剩 408）。
        BASE_MEAL_TOTAL = base.values().stream().mapToInt(Integer::intValue).sum();
    }

    private final DietRecordMapper dietRecordMapper;
    private final DietItemMapper dietItemMapper;
    private final FoodMapper foodMapper;
    private final UserMapper userMapper;
    private final SportRecordMapper sportRecordMapper;

    /** 校验记录里的图片地址确实由本图床签发 */
    private final StorageService storageService;

    // ---------------------------------------------------------------
    // 新增
    // ---------------------------------------------------------------

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RecordVO create(Long userId, RecordCreateReq req) {
        validateMealType(req.getMealType());
        validateSnackTag(req.getSnackTag());

        LocalDate date = req.getRecordDate() != null ? req.getRecordDate() : LocalDate.now();
        validateNotFuture(date);
        LocalTime time = req.getRecordTime() != null ? req.getRecordTime() : LocalTime.now().withNano(0);

        // 先按食材库计算每条明细的热量（失败直接抛错，不写半条数据）
        List<DietItem> items = new ArrayList<>();
        int totalKcal = 0;
        for (int i = 0; i < req.getItems().size(); i++) {
            RecordCreateReq.Item it = req.getItems().get(i);
            DietItem item = buildItem(userId, it.getFoodId(), it.getFoodName(), it.getEstKcal(), it.getWeightG(), it.getSortOrder(), i);
            totalKcal += item.getKcal();
            items.add(item);
        }

        DietRecord record = new DietRecord();
        record.setUserId(userId);
        record.setRecordDate(date);
        record.setRecordTime(time);
        record.setMealType(req.getMealType());
        record.setSnackTag(req.getSnackTag());
        record.setSourceType("manual");
        record.setName(resolveName(req.getName(), items.get(0).getFoodName()));
        record.setTotalKcal(totalKcal);
        record.setImageUrl(sanitizeImageUrl(req.getImageUrl()));
        record.setIsDeleted(0);
        dietRecordMapper.insert(record);

        for (DietItem item : items) {
            item.setRecordId(record.getId());
            dietItemMapper.insert(item);
        }

        log.info("[record] 新增饮食记录 id={} userId={} date={} totalKcal={}",
                record.getId(), userId, date, totalKcal);
        return RecordVO.from(record, listItems(record.getId()));
    }

    // ---------------------------------------------------------------
    // 编辑（整条替换明细，日期不可改）
    // ---------------------------------------------------------------

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RecordVO update(Long userId, Long id, RecordUpdateReq req) {
        validateMealType(req.getMealType());
        validateSnackTag(req.getSnackTag());
        DietRecord record = requireOwnRecord(userId, id);

        List<DietItem> items = new ArrayList<>();
        int totalKcal = 0;
        for (int i = 0; i < req.getItems().size(); i++) {
            RecordUpdateReq.Item it = req.getItems().get(i);
            DietItem item = buildItem(userId, it.getFoodId(), it.getFoodName(), it.getEstKcal(), it.getWeightG(), it.getSortOrder(), i);
            totalKcal += item.getKcal();
            items.add(item);
        }

        record.setMealType(req.getMealType());
        record.setSnackTag(req.getSnackTag());
        if (req.getRecordTime() != null) {
            record.setRecordTime(req.getRecordTime());
        }
        record.setName(resolveName(req.getName(), items.get(0).getFoodName()));
        record.setTotalKcal(totalKcal);
        dietRecordMapper.updateById(record);

        // 整条替换明细：先删旧明细，再插新明细
        dietItemMapper.delete(new LambdaQueryWrapper<DietItem>().eq(DietItem::getRecordId, id));
        for (DietItem item : items) {
            item.setRecordId(id);
            dietItemMapper.insert(item);
        }

        log.info("[record] 编辑饮食记录 id={} userId={} totalKcal={}", id, userId, totalKcal);
        return RecordVO.from(record, listItems(id));
    }

    // ---------------------------------------------------------------
    // 删除（逻辑删除）
    // ---------------------------------------------------------------

    @Override
    public void delete(Long userId, Long id) {
        requireOwnRecord(userId, id);
        // @TableLogic：deleteById 会转为 update is_deleted = 1
        dietRecordMapper.deleteById(id);
        log.info("[record] 删除饮食记录 id={} userId={}", id, userId);
    }

    // ---------------------------------------------------------------
    // 按日期查询
    // ---------------------------------------------------------------

    @Override
    public List<RecordVO> listByDate(Long userId, LocalDate date) {
        LocalDate target = date != null ? date : LocalDate.now();

        List<DietRecord> records = dietRecordMapper.selectList(new LambdaQueryWrapper<DietRecord>()
                .eq(DietRecord::getUserId, userId)
                .eq(DietRecord::getRecordDate, target)
                .orderByAsc(DietRecord::getRecordTime)
                .orderByAsc(DietRecord::getId));
        if (records.isEmpty()) {
            return List.of();
        }

        List<Long> recordIds = records.stream().map(DietRecord::getId).toList();
        List<DietItem> items = dietItemMapper.selectList(new LambdaQueryWrapper<DietItem>()
                .in(DietItem::getRecordId, recordIds)
                .orderByAsc(DietItem::getSortOrder)
                .orderByAsc(DietItem::getId));
        Map<Long, List<DietItem>> grouped = items.stream()
                .collect(Collectors.groupingBy(DietItem::getRecordId));

        return records.stream()
                .map(r -> RecordVO.from(r, grouped.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    // ---------------------------------------------------------------
    // 当日汇总
    // ---------------------------------------------------------------

    @Override
    public RecordSummaryVO summary(Long userId, LocalDate date) {
        LocalDate target = date != null ? date : LocalDate.now();

        List<DietRecord> records = dietRecordMapper.selectList(new LambdaQueryWrapper<DietRecord>()
                .eq(DietRecord::getUserId, userId)
                .eq(DietRecord::getRecordDate, target));
        int totalKcal = records.stream()
                .mapToInt(r -> r.getTotalKcal() == null ? 0 : r.getTotalKcal())
                .sum();

        User user = userMapper.selectById(userId);
        Integer goalIntake = user != null ? user.getGoalIntake() : null;

        RecordSummaryVO vo = new RecordSummaryVO();
        vo.setDate(target);
        vo.setTotalKcal(totalKcal);
        vo.setExerciseKcal(sumExerciseKcal(userId, target));
        vo.setGoalIntake(goalIntake);
        vo.setMealTarget(mealTarget(goalIntake));

        if (goalIntake == null || goalIntake <= 0) {
            vo.setRemaining(null);
            vo.setNetRemaining(null);
            vo.setProgress(null);
        } else {
            int remaining = goalIntake - totalKcal;
            vo.setRemaining(remaining);
            vo.setNetRemaining(remaining + vo.getExerciseKcal());
            vo.setProgress(BigDecimal.valueOf(totalKcal)
                    .divide(BigDecimal.valueOf(goalIntake), 2, RoundingMode.HALF_UP));
        }
        return vo;
    }

    /** 当日运动消耗合计 */
    private int sumExerciseKcal(Long userId, LocalDate target) {
        List<SportRecord> sports = sportRecordMapper.selectList(new LambdaQueryWrapper<SportRecord>()
                .eq(SportRecord::getUserId, userId)
                .eq(SportRecord::getRecordDate, target));
        return sports.stream()
                .mapToInt(s -> s.getConsumeKcal() == null ? 0 : s.getConsumeKcal())
                .sum();
    }

    /**
     * 分餐目标：固定比例 500 : 700 : 600 : 300（基准 1800kcal）等比缩放到 goalIntake。
     *
     * 为什么要等比缩放：这四个数是「2100kcal 场景下」的经验值，用户目标改成 1500 或 2200 时
     * 直接返回原值会让四项之和不等于目标，前端进度条就永远对不上账。
     * 四舍五入产生的误差补到午餐上，保证 sum(mealTarget) == goalIntake。
     */
    private Map<String, Integer> mealTarget(Integer goalIntake) {
        if (goalIntake == null || goalIntake <= 0) {
            return Map.of();
        }
        double ratio = goalIntake / (double) BASE_MEAL_TOTAL;
        Map<String, Integer> target = new LinkedHashMap<>();
        int sum = 0;
        for (Map.Entry<String, Integer> e : BASE_MEAL_TARGET.entrySet()) {
            int v = (int) Math.round(e.getValue() * ratio);
            target.put(e.getKey(), v);
            sum += v;
        }
        target.put("lunch", target.get("lunch") + (goalIntake - sum));
        return target;
    }

    // ---------------------------------------------------------------
    // 内部方法
    // ---------------------------------------------------------------

    /** 校验餐次合法性 */
    private void validateMealType(String mealType) {
        if (!MEAL_TYPES.contains(mealType)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "mealType 仅支持 " + MEAL_TYPES);
        }
    }

    /** 校验加餐子标签合法性（可空） */
    private void validateSnackTag(String snackTag) {
        if (snackTag != null && !snackTag.isBlank() && !SNACK_TAGS.contains(snackTag)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "snackTag 仅支持 " + SNACK_TAGS);
        }
    }

    /** 不允许录入未来日期 */
    private void validateNotFuture(LocalDate date) {
        if (date.isAfter(LocalDate.now())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不允许录入未来日期");
        }
    }

    /** 校验记录存在且属于当前用户 */
    private DietRecord requireOwnRecord(Long userId, Long id) {
        DietRecord record = dietRecordMapper.selectById(id);
        if (record == null || !record.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "饮食记录不存在");
        }
        return record;
    }

    /**
     * 按食材库构建明细。
     *
     * 校验：
     * 1. 食材必须存在且启用；
     * 2. 个人食材必须归当前用户所有（不能引用他人的个人食材）。
     *
     * 热量 = round(kcalPer100g × 克重 × 食部 / 100)，作为快照落库。
     * foodId 为空时走估算分支：只收调用方带过来的 estKcal，标 kcal_source='est'。
     * 这样菜品里「库中没有的食材」也能进记录，不会因为一个调料缺条目就整条录不进去。
     */
    private DietItem buildItem(Long userId, Long foodId, String foodName, Integer estKcal,
                               Integer weightG, Integer sortOrder, int index) {

        if (foodId == null) {
            String name = foodName == null ? null : foodName.trim();
            if (name == null || name.isEmpty()) {
                throw new BizException(ErrorCode.BAD_REQUEST,
                        "食材ID与食材名不能同时为空");
            }
            if (estKcal == null) {
                throw new BizException(ErrorCode.BAD_REQUEST,
                        "食材「" + name + "」未入库，需同时提交估算热量 estKcal");
            }
            DietItem est = new DietItem();
            est.setFoodName(name);
            est.setWeightG(weightG);
            est.setKcal(estKcal);
            est.setSortOrder(sortOrder != null ? sortOrder : index + 1);
            est.setKcalSource("est");
            return est;
        }

        Food food = foodMapper.selectById(foodId);
        if (food == null || food.getIsEnable() == null || food.getIsEnable() != 1) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "食材不存在或已停用（foodId=" + foodId + "），请先创建个人食材");
        }
        boolean personal = food.getIsPersonal() != null && food.getIsPersonal() == 1;
        if (personal && !userId.equals(food.getOwnerUserId())) {
            // 不暴露他人食材是否存在，统一按「不可用」处理
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "食材不可用（foodId=" + foodId + "），请先创建个人食材");
        }

        DietItem item = new DietItem();
        item.setFoodId(foodId);
        item.setFoodName(food.getFoodName());
        item.setWeightG(weightG);
        item.setKcal(computeKcal(food.getKcalPer100g(), food.getEdibleRatio(), weightG));
        item.setSortOrder(sortOrder != null ? sortOrder : index + 1);
        item.setKcalSource("db");
        return item;
    }

    /**
     * 热量计算：kcal/100g（可食部）× 毛重 × 可食部比例 / 100，四舍五入取整。
     * 用户录入的克重按毛重理解；历史食材没有 edible_ratio，按 1 处理。
     */
    private int computeKcal(Integer kcalPer100g, BigDecimal edibleRatio, Integer weightG) {
        if (kcalPer100g == null || weightG == null) {
            return 0;
        }
        float ratio = edibleRatio == null ? 1f : edibleRatio.floatValue();
        return Math.round(kcalPer100g * weightG * ratio / 100.0f);
    }

    /** 记录名称：优先用传入值，为空则取第一个食材名 */
    private String resolveName(String name, String fallback) {
        return (name == null || name.isBlank()) ? fallback : name;
    }

    /**
     * 图片路径只认本服务签发的（/api/v1/file/meal/...）。
     * 前端把 scan 返回的 imageUrl 原样带回来就行；外链、相对路径、超长串一律丢弃，不写脏数据。
     */
    private String sanitizeImageUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String trimmed = url.trim();
        if (trimmed.length() > 500) {
            return null;
        }
        return storageService.isOwnPath(trimmed) ? trimmed : null;
    }

    /** 查询单条记录的全部明细 */
    private List<DietItem> listItems(Long recordId) {
        return dietItemMapper.selectList(new LambdaQueryWrapper<DietItem>()
                .eq(DietItem::getRecordId, recordId)
                .orderByAsc(DietItem::getSortOrder)
                .orderByAsc(DietItem::getId));
    }
}
