package com.jiuyikou.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 新增运动记录请求
 *
 * 两种用法：
 * 1. 选字典运动 → 只传 sportId + durationMin，MET 由后端查字典；
 * 2. 自定义运动 → 传 sportName + met（此时 sportId 传空）。
 *
 * 消耗热量一律后端算，前端传什么都会被忽略。
 */
@Data
public class SportCreateReq {

    /** 记录日期，不传默认今天；不允许未来 */
    private LocalDate recordDate;

    /** 记录时间，不传默认当前时间 */
    private LocalTime recordTime;

    /** 运动字典 ID（选预置运动时必填） */
    private Long sportId;

    /** 自定义运动名（sportId 为空时必填） */
    @Size(max = 32, message = "运动名不能超过 32 个字符")
    private String sportName;

    /** 自定义 MET（sportId 为空时必填，0.5-25） */
    @jakarta.validation.constraints.DecimalMin(value = "0.5", message = "MET 不能低于 0.5")
    @jakarta.validation.constraints.DecimalMax(value = "25", message = "MET 不能高于 25")
    private BigDecimal met;

    /** 时长（分钟） */
    @NotNull(message = "时长不能为空")
    @Min(value = 1, message = "时长必须大于 0 分钟")
    @Max(value = 1440, message = "时长不能超过 1440 分钟")
    private Integer durationMin;
}