package com.jiuyikou.dto;

import com.jiuyikou.entity.SportRecord;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** 运动记录视图对象 */
@Data
public class SportRecordVO {

    private Long id;

    private LocalDate recordDate;

    private LocalTime recordTime;

    private Long sportId;

    private String sportName;

    private Integer durationMin;

    private BigDecimal met;

    /** 消耗 kcal（后端按 MET × 体重 × 时长 计算） */
    private Integer consumeKcal;

    public static SportRecordVO from(SportRecord r) {
        SportRecordVO vo = new SportRecordVO();
        vo.setId(r.getId());
        vo.setRecordDate(r.getRecordDate());
        vo.setRecordTime(r.getRecordTime());
        vo.setSportId(r.getSportId());
        vo.setSportName(r.getSportName());
        vo.setDurationMin(r.getDurationMin());
        vo.setMet(r.getMet());
        vo.setConsumeKcal(r.getConsumeKcal());
        return vo;
    }
}