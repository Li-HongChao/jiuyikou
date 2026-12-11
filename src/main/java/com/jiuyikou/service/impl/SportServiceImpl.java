package com.jiuyikou.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.dto.SportCreateReq;
import com.jiuyikou.dto.SportLibVO;
import com.jiuyikou.dto.SportRecordVO;
import com.jiuyikou.dto.SportUpdateReq;
import com.jiuyikou.entity.SportLib;
import com.jiuyikou.entity.SportRecord;
import com.jiuyikou.entity.User;
import com.jiuyikou.mapper.SportLibMapper;
import com.jiuyikou.mapper.SportRecordMapper;
import com.jiuyikou.mapper.UserMapper;
import com.jiuyikou.service.ISportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 运动记录实现
 *
 * 消耗口径（对齐 API 契约第 5 章）：consumeKcal = MET × 体重(kg) × 时长(h)
 *
 * 三个容易踩的点：
 * 1. 体重用「记录时刻的档案体重」并落快照，用户以后减肥成功，历史记录的消耗不该被改写；
 * 2. MET 同样快照，字典里的值以后调整也不影响历史；
 * 3. 档案没填体重算不了消耗，直接报错让用户先补档案，而不是拿 60kg 瞎算。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SportServiceImpl implements ISportService {

    private final SportLibMapper sportLibMapper;
    private final SportRecordMapper sportRecordMapper;
    private final UserMapper userMapper;

    @Override
    public List<SportLibVO> listLib() {
        List<SportLib> libs = sportLibMapper.selectList(new LambdaQueryWrapper<SportLib>()
                .eq(SportLib::getIsEnable, 1)
                .orderByAsc(SportLib::getId));
        return libs.stream().map(l -> {
            SportLibVO vo = new SportLibVO();
            vo.setId(l.getId());
            vo.setSportName(l.getSportName());
            vo.setCategory(l.getCategory());
            vo.setMet(l.getMet());
            return vo;
        }).toList();
    }

    @Override
    public List<SportRecordVO> listByDate(Long userId, LocalDate date) {
        LocalDate target = date != null ? date : LocalDate.now();
        List<SportRecord> rows = sportRecordMapper.selectList(new LambdaQueryWrapper<SportRecord>()
                .eq(SportRecord::getUserId, userId)
                .eq(SportRecord::getRecordDate, target)
                .orderByAsc(SportRecord::getRecordTime)
                .orderByAsc(SportRecord::getId));
        return rows.stream().map(SportRecordVO::from).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SportRecordVO create(Long userId, SportCreateReq req) {
        LocalDate date = req.getRecordDate() != null ? req.getRecordDate() : LocalDate.now();
        if (date.isAfter(LocalDate.now())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不允许录入未来日期");
        }
        LocalTime time = req.getRecordTime() != null ? req.getRecordTime() : LocalTime.now().withNano(0);

        String sportName;
        BigDecimal met;
        if (req.getSportId() != null) {
            SportLib lib = requireLib(req.getSportId());
            sportName = lib.getSportName();
            met = lib.getMet();
        } else {
            if (req.getSportName() == null || req.getSportName().isBlank() || req.getMet() == null) {
                throw new BizException(ErrorCode.BAD_REQUEST, "自定义运动需要 sportName 和 met");
            }
            sportName = req.getSportName();
            met = req.getMet();
        }

        BigDecimal weight = requireUserWeight(userId);

        SportRecord record = new SportRecord();
        record.setUserId(userId);
        record.setRecordDate(date);
        record.setRecordTime(time);
        record.setSportId(req.getSportId());
        record.setSportName(sportName);
        record.setDurationMin(req.getDurationMin());
        record.setMet(met);
        record.setWeightSnapshot(weight);
        record.setConsumeKcal(computeKcal(met, weight, req.getDurationMin()));
        record.setSourceType("manual");
        record.setIsDeleted(0);
        sportRecordMapper.insert(record);

        log.info("[sport] 新增运动记录 id={} userId={} {} {}min consume={}kcal",
                record.getId(), userId, sportName, req.getDurationMin(), record.getConsumeKcal());
        return SportRecordVO.from(record);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SportRecordVO update(Long userId, Long id, SportUpdateReq req) {
        SportRecord record = requireOwn(userId, id);

        String sportName;
        BigDecimal met;
        if (req.getSportId() != null) {
            SportLib lib = requireLib(req.getSportId());
            sportName = lib.getSportName();
            met = lib.getMet();
            record.setSportId(req.getSportId());
        } else if (req.getSportName() != null && !req.getSportName().isBlank() && req.getMet() != null) {
            sportName = req.getSportName();
            met = req.getMet();
            record.setSportId(null);
        } else {
            // 只改时长：沿用原来的运动与 MET
            sportName = record.getSportName();
            met = record.getMet();
        }

        BigDecimal weight = record.getWeightSnapshot() != null
                ? record.getWeightSnapshot()
                : requireUserWeight(userId);

        record.setSportName(sportName);
        record.setMet(met);
        record.setDurationMin(req.getDurationMin());
        record.setWeightSnapshot(weight);
        record.setConsumeKcal(computeKcal(met, weight, req.getDurationMin()));
        if (req.getRecordTime() != null) {
            record.setRecordTime(req.getRecordTime());
        }
        sportRecordMapper.updateById(record);

        log.info("[sport] 编辑运动记录 id={} userId={} consume={}kcal", id, userId, record.getConsumeKcal());
        return SportRecordVO.from(record);
    }

    @Override
    public void delete(Long userId, Long id) {
        requireOwn(userId, id);
        sportRecordMapper.deleteById(id);
        log.info("[sport] 删除运动记录 id={} userId={}", id, userId);
    }

    // ---------------------------------------------------------------
    // 内部方法
    // ---------------------------------------------------------------

    /** MET × 体重(kg) × 时长(h)，四舍五入取整 */
    private int computeKcal(BigDecimal met, BigDecimal weight, Integer minutes) {
        return met.multiply(weight)
                .multiply(BigDecimal.valueOf(minutes))
                .divide(BigDecimal.valueOf(60), 0, RoundingMode.HALF_UP)
                .intValue();
    }

    private SportLib requireLib(Long sportId) {
        SportLib lib = sportLibMapper.selectById(sportId);
        if (lib == null || lib.getIsEnable() == null || lib.getIsEnable() != 1) {
            throw new BizException(ErrorCode.BAD_REQUEST, "运动项目不存在或已停用");
        }
        return lib;
    }

    private SportRecord requireOwn(Long userId, Long id) {
        SportRecord record = sportRecordMapper.selectById(id);
        if (record == null || !record.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "运动记录不存在");
        }
        return record;
    }

    /** 消耗计算强依赖体重，档案没填就直接挡回去 */
    private BigDecimal requireUserWeight(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null || user.getWeight() == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先在档案中填写体重，才能计算运动消耗");
        }
        return user.getWeight();
    }
}