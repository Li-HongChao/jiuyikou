package com.jiuyikou.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiuyikou.common.CalorieCalculator;
import com.jiuyikou.dto.BodyLogVO;
import com.jiuyikou.dto.BodyPointVO;
import com.jiuyikou.entity.BodySnapshot;
import com.jiuyikou.entity.User;
import com.jiuyikou.mapper.BodySnapshotMapper;
import com.jiuyikou.mapper.UserMapper;
import com.jiuyikou.service.IBodyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * 体重打卡实现
 *
 * 功能要点：
 * 1. 一天一条快照，靠唯一索引 uk_user_date 保证不重复；
 * 2. 打卡后同步 t_user.weight，并按新的体重重算 TDEE —— 否则体重变了 TDEE 还是旧值，热量环会失真；
 * 3. goalIntake 不跟着自动改：那是用户自己定的目标，只补空值，不覆盖。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BodyServiceImpl implements IBodyService {

    /** 允许的查询区间 */
    private static final Set<Integer> ALLOWED_RANGES = Set.of(7, 30, 90);
    private static final int DEFAULT_RANGE = 7;

    private final BodySnapshotMapper bodySnapshotMapper;
    private final UserMapper userMapper;

    @Override
    public BodyLogVO list(Long userId, Integer range) {
        int days = (range == null || !ALLOWED_RANGES.contains(range)) ? DEFAULT_RANGE : range;
        // 近 7 天 = 今天往前推 6 天，包含今天
        LocalDate start = LocalDate.now().minusDays(days - 1L);

        List<BodySnapshot> rows = bodySnapshotMapper.selectList(new LambdaQueryWrapper<BodySnapshot>()
                .eq(BodySnapshot::getUserId, userId)
                .ge(BodySnapshot::getSnapshotDate, start)
                .orderByAsc(BodySnapshot::getSnapshotDate));

        BodyLogVO vo = new BodyLogVO();
        vo.setRange(days);
        vo.setList(rows.stream()
                .map(r -> new BodyPointVO(r.getSnapshotDate(), r.getWeight()))
                .toList());
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BodyPointVO save(Long userId, BigDecimal weight) {
        LocalDate today = LocalDate.now();

        BodySnapshot exist = bodySnapshotMapper.selectOne(new LambdaQueryWrapper<BodySnapshot>()
                .eq(BodySnapshot::getUserId, userId)
                .eq(BodySnapshot::getSnapshotDate, today));

        if (exist == null) {
            BodySnapshot snapshot = new BodySnapshot();
            snapshot.setUserId(userId);
            snapshot.setSnapshotDate(today);
            snapshot.setWeight(weight);
            bodySnapshotMapper.insert(snapshot);
        } else {
            exist.setWeight(weight);
            bodySnapshotMapper.updateById(exist);
        }

        syncUserWeight(userId, weight);

        log.info("[body] 体重打卡 userId={} date={} weight={}", userId, today, weight);
        return new BodyPointVO(today, weight);
    }

    /**
     * 同步档案体重并重算 TDEE。
     * TDEE 依赖体重，不同步就会出现「档案 78.5kg、体重页 77.2kg、热量目标按 78.5kg 算」的三方打架。
     */
    private void syncUserWeight(Long userId, BigDecimal weight) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            return;
        }
        user.setWeight(weight);

        Integer tdee = CalorieCalculator.calcTdee(
                user.getGender(), user.getBirthDate(), user.getHeight(), weight, user.getActivityLevel());
        if (tdee != null) {
            user.setTdee(tdee);
            if (user.getGoalIntake() == null) {
                user.setGoalIntake(CalorieCalculator.defaultGoalIntake(tdee));
            }
        }
        userMapper.updateById(user);
    }
}