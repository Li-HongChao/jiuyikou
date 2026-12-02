package com.jiuyikou.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 当日饮食汇总（软需 3.4 营养数据统计 + 4.5 数据联动）
 */
@Data
public class RecordSummaryVO {

    /** 统计日期 */
    private LocalDate date;

    /** 当日总摄入 kcal */
    private Integer totalKcal;

    /** 当日运动消耗 kcal（运动模块为 P1，MVP 固定 0） */
    private Integer exerciseKcal;

    /** 目标摄入 kcal（来自用户档案 goalIntake，可能为空） */
    private Integer goalIntake;

    /** 剩余可摄入 = goalIntake - totalKcal（目标为空时为 null） */
    private Integer remaining;

    /** 运动抵扣后的可摄入 = goalIntake - totalKcal + exerciseKcal（目标为空时为 null） */
    private Integer netRemaining;

    /** 摄入进度 = totalKcal / goalIntake，保留两位小数（目标为空时为 null） */
    private BigDecimal progress;
}
