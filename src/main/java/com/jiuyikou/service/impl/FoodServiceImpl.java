package com.jiuyikou.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.dto.FoodPersonalCreateReq;
import com.jiuyikou.dto.FoodPersonalUpdateReq;
import com.jiuyikou.dto.FoodVO;
import com.jiuyikou.dto.PageResult;
import com.jiuyikou.entity.Food;
import com.jiuyikou.mapper.FoodMapper;
import com.jiuyikou.service.IFoodService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * 食物库实现（只读 + 旁路缓存 + 个人食材）
 *
 * 缓存三防：
 *  1. 防穿透：查不到写 __EMPTY__ 占位、短 TTL 60s；
 *  2. 防击穿：热点 key 过期瞬间用互斥锁只放一个请求回源；
 *  3. 防雪崩：TTL = 300s + 随机 0~60s。
 *
 * 个人食材：
 *  - 公共列表只查 is_personal = 0，个人食材不污染公共库；
 *  - 详情接口对个人食材做归属校验，非归属用户返回 404；
 *  - 个人食材不写共享缓存，避免多用户串号。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FoodServiceImpl implements IFoodService {

    /** 允许的分类（非法值直接 400） */
    private static final Set<String> CATEGORIES = Set.of("staple", "protein", "vegetable", "other");

    /** 空值占位（防穿透） */
    private static final String EMPTY_MARK = "__EMPTY__";

    private static final long TTL_SECONDS = 300;
    private static final long EMPTY_TTL_SECONDS = 60;
    private static final int TTL_JITTER_SECONDS = 60;

    private static final long LOCK_TTL_SECONDS = 10;
    private static final long LOCK_WAIT_MS = 50;

    private final FoodMapper foodMapper;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    // ---------------------------------------------------------------
    // 公共食物库（只读 + 缓存）
    // ---------------------------------------------------------------

    @Override
    public PageResult<FoodVO> list(String category, String keyword, long page, long size) {
        if (category != null && !category.isBlank() && !CATEGORIES.contains(category)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "category 仅支持 " + CATEGORIES);
        }
        if (page < 1) {
            page = 1;
        }
        // 越界就 clamp 到边界，不要静默重置成 20：
        // 前端传 size=101 期望"尽量多"，给回 20 会让人以为分页坏了
        if (size < 1) {
            size = 20;
        } else if (size > 100) {
            size = 100;
        }
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.length() > 32) {
            throw new BizException(ErrorCode.BAD_REQUEST, "keyword 不能超过 32 个字符");
        }

        String key = "food:list:" + (category == null || category.isBlank() ? "all" : category)
                + ":" + (kw.isEmpty() ? "-" : kw) + ":" + page + ":" + size;

        String raw = getRaw(key);
        if (raw != null) {
            PageResult<FoodVO> cached = parse(raw, new TypeReference<PageResult<FoodVO>>() {
            });
            if (cached != null) {
                log.info("[food] CACHE HIT {}", key);
                return cached;
            }
        }
        log.info("[food] CACHE MISS {}", key);

        // 只查公共食材（is_personal = 0）+ 启用状态，按 id 升序保证分页稳定
        LambdaQueryWrapper<Food> wrapper = new LambdaQueryWrapper<Food>()
                .eq(Food::getIsEnable, 1)
                .eq(Food::getIsPersonal, 0)
                .orderByAsc(Food::getId);
        if (category != null && !category.isBlank()) {
            wrapper.eq(Food::getCategory, category);
        }
        if (!kw.isEmpty()) {
            // 转义 like 通配符，避免用户输入 % 或 _ 变成全表扫描式匹配
            String escaped = kw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
            wrapper.like(Food::getFoodName, escaped);
        }
        Page<Food> dbPage = foodMapper.selectPage(new Page<>(page, size), wrapper);
        List<FoodVO> records = dbPage.getRecords().stream().map(FoodVO::from).toList();
        PageResult<FoodVO> result = PageResult.of(dbPage, records);

        String json = toJson(result);
        if (json != null) {
            setRaw(key, result.getTotal() == 0 ? EMPTY_TTL_SECONDS : randomTtl(), json);
        }
        return result;
    }

    @Override
    public FoodVO detail(Long id) {
        if (id == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "id 不能为空");
        }
        String key = "food:detail:" + id;

        // 缓存只存公共食材，命中即可直接返回
        FoodVO cached = readDetail(key, getRaw(key));
        if (cached != null) {
            return cached;
        }

        // 防击穿：热点 key 过期瞬间，只放一个请求回源
        String lockKey = "lock:food:detail:" + id;
        boolean locked = tryLock(lockKey);
        if (!locked) {
            sleepQuietly(LOCK_WAIT_MS);
            cached = readDetail(key, getRaw(key));
            if (cached != null) {
                return cached;
            }
            log.warn("[food] 击穿等待超时，降级查库 {}", key);
        }

        try {
            Food food = foodMapper.selectById(id);
            if (food == null || food.getIsEnable() == null || food.getIsEnable() != 1) {
                setRaw(key, EMPTY_TTL_SECONDS, EMPTY_MARK);
                throw new BizException(ErrorCode.NOT_FOUND, "食物不存在");
            }

            boolean personal = food.getIsPersonal() != null && food.getIsPersonal() == 1;
            if (personal) {
                // 个人食材：只有归属用户可见（未登录或非归属一律 404，不泄露存在性）
                Long current = currentUserIdOrNull();
                if (current == null || !current.equals(food.getOwnerUserId())) {
                    throw new BizException(ErrorCode.NOT_FOUND, "食物不存在");
                }
            }

            FoodVO vo = FoodVO.from(food);
            // 只有公共食材写共享缓存，个人食材不写
            if (!personal) {
                String json = toJson(vo);
                if (json != null) {
                    setRaw(key, randomTtl(), json);
                }
            }
            return vo;
        } finally {
            if (locked) {
                releaseLock(lockKey);
            }
        }
    }

    // ---------------------------------------------------------------
    // 个人食材（不走缓存）
    // ---------------------------------------------------------------

    @Override
    public FoodVO createPersonal(Long userId, FoodPersonalCreateReq req) {
        // 幂等：同一用户已有同名个人食材，直接返回已有的
        Food exists = foodMapper.selectOne(new LambdaQueryWrapper<Food>()
                .eq(Food::getOwnerUserId, userId)
                .eq(Food::getIsPersonal, 1)
                .eq(Food::getFoodName, req.getFoodName().trim())
                .last("limit 1"));
        if (exists != null) {
            log.info("[food] 个人食材已存在，直接返回 id={} userId={}", exists.getId(), userId);
            return FoodVO.from(exists);
        }

        Food food = new Food();
        food.setFoodName(req.getFoodName().trim());
        food.setCategory("other");
        food.setKcalPer100g(req.getKcalPer100g());
        food.setDisplayUnit(StringUtils.hasText(req.getDisplayUnit()) ? req.getDisplayUnit() : "100g");
        food.setIsEnable(1);
        food.setOwnerUserId(userId);
        food.setIsPersonal(1);
        foodMapper.insert(food);

        log.info("[food] 新增个人食材 id={} userId={} name={} kcalPer100g={}",
                food.getId(), userId, food.getFoodName(), food.getKcalPer100g());
        return FoodVO.from(food);
    }

    @Override
    public List<FoodVO> listMy(Long userId) {
        List<Food> foods = foodMapper.selectList(new LambdaQueryWrapper<Food>()
                .eq(Food::getOwnerUserId, userId)
                .eq(Food::getIsPersonal, 1)
                .eq(Food::getIsEnable, 1)
                .orderByDesc(Food::getId));
        return foods.stream().map(FoodVO::from).toList();
    }

    @Override
    public FoodVO updatePersonal(Long userId, Long id, FoodPersonalUpdateReq req) {
        Food food = requireOwnPersonal(userId, id);

        boolean changed = false;
        if (StringUtils.hasText(req.getFoodName())) {
            String name = req.getFoodName().trim();
            if (!name.equals(food.getFoodName())) {
                // 同用户下不允许两个同名个人食材，否则创建接口的幂等语义会被绕过
                Food dup = foodMapper.selectOne(new LambdaQueryWrapper<Food>()
                        .eq(Food::getOwnerUserId, userId)
                        .eq(Food::getIsPersonal, 1)
                        .eq(Food::getIsEnable, 1)
                        .eq(Food::getFoodName, name)
                        .ne(Food::getId, id)
                        .last("limit 1"));
                if (dup != null) {
                    throw new BizException(ErrorCode.CONFLICT, "已有同名个人食材");
                }
                food.setFoodName(name);
                changed = true;
            }
        }
        if (req.getKcalPer100g() != null) {
            food.setKcalPer100g(req.getKcalPer100g());
            changed = true;
        }
        if (StringUtils.hasText(req.getDisplayUnit())) {
            food.setDisplayUnit(req.getDisplayUnit().trim());
            changed = true;
        }
        if (!changed) {
            throw new BizException(ErrorCode.BAD_REQUEST, "没有需要更新的字段");
        }

        foodMapper.updateById(food);
        evictDetail(id);
        log.info("[food] 修改个人食材 id={} userId={}", id, userId);
        return FoodVO.from(food);
    }

    @Override
    public void deletePersonal(Long userId, Long id) {
        Food food = requireOwnPersonal(userId, id);
        // 软删除：diet_item 里存的是 food_id + 名称/热量快照，
        // 物理删会让历史引用彻底悬空，置 is_enable=0 后列表/详情都查不到，效果等同删除
        food.setIsEnable(0);
        foodMapper.updateById(food);
        evictDetail(id);
        log.info("[food] 删除个人食材（软删）id={} userId={}", id, userId);
    }

    /** 个人食材归属校验：不是本人的一律 404，不泄露「这条数据存在」 */
    private Food requireOwnPersonal(Long userId, Long id) {
        Food food = id == null ? null : foodMapper.selectById(id);
        if (food == null
                || food.getIsEnable() == null || food.getIsEnable() != 1
                || food.getIsPersonal() == null || food.getIsPersonal() != 1
                || !userId.equals(food.getOwnerUserId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "食物不存在");
        }
        return food;
    }

    /** 删/改后清掉详情缓存（个人食材本不写缓存，防的是 id 曾被公共缓存污染的历史残留） */
    private void evictDetail(Long id) {
        try {
            redisTemplate.delete("food:detail:" + id);
        } catch (Exception e) {
            log.warn("[food] 清除详情缓存失败（忽略）id={} err={}", id, e.getMessage());
        }
    }

    // ---------------------------------------------------------------
    // 缓存读写（统一 try/catch 降级）
    // ---------------------------------------------------------------

    private FoodVO readDetail(String key, String raw) {
        if (raw == null) {
            log.info("[food] CACHE MISS {}", key);
            return null;
        }
        if (EMPTY_MARK.equals(raw)) {
            log.info("[food] CACHE HIT(EMPTY) {}", key);
            throw new BizException(ErrorCode.NOT_FOUND, "食物不存在");
        }
        FoodVO cached = parse(raw, new TypeReference<FoodVO>() {
        });
        if (cached != null) {
            log.info("[food] CACHE HIT {}", key);
        }
        return cached;
    }

    private boolean tryLock(String lockKey) {
        try {
            return Boolean.TRUE.equals(redisTemplate.opsForValue()
                    .setIfAbsent(lockKey, "1", LOCK_TTL_SECONDS, TimeUnit.SECONDS));
        } catch (Exception e) {
            log.warn("[food] 抢锁异常（降级无锁查库）: {}", e.getMessage());
            return false;
        }
    }

    private void releaseLock(String lockKey) {
        try {
            redisTemplate.delete(lockKey);
        } catch (Exception e) {
            log.warn("[food] 释放锁失败（忽略，{}s 后自动过期）: {}", LOCK_TTL_SECONDS, e.getMessage());
        }
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String getRaw(String key) {
        try {
            return redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            log.warn("[food] Redis 读取失败，降级查库 key={} err={}", key, e.getMessage());
            return null;
        }
    }

    private void setRaw(String key, long ttlSeconds, String value) {
        try {
            redisTemplate.opsForValue().set(key, value, ttlSeconds, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("[food] Redis 写入失败（忽略）key={} err={}", key, e.getMessage());
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("[food] JSON 序列化失败（跳过缓存）: {}", e.getMessage());
            return null;
        }
    }

    private <T> T parse(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            log.warn("[food] 缓存反序列化失败（当作未命中）: {}", e.getMessage());
            return null;
        }
    }

    /** TTL = 300s + 随机 0~60s（防雪崩） */
    private long randomTtl() {
        return TTL_SECONDS + ThreadLocalRandom.current().nextInt(TTL_JITTER_SECONDS + 1);
    }

    /** 当前登录用户 ID；未登录返回 null（不抛异常，供公共接口内部判断） */
    private Long currentUserIdOrNull() {
        try {
            return cn.dev33.satoken.stp.StpUtil.getLoginIdAsLong();
        } catch (Exception e) {
            return null;
        }
    }
}
