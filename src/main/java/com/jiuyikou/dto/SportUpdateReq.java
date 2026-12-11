package com.jiuyikou.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * 编辑运动记录请求
 *
 * 与饮食记录保持一致：日期不可改（录错删除重录），其余字段可整条替换。
 * 换了运动项目就重算消耗，不用前端传 kcal。
 */
@Data
public class SportUpdateReq {

    private LocalTime recordTime;

    private Long sportId;

    @Size(max = 32, message = "运动名不能超过 32 个字符")
    private String sportName;

    @DecimalMin(value = "0.5", message = "MET 不能低于 0.5")
    @DecimalMax(value = "25", message = "MET 不能高于 25")
    private BigDecimal met;

    @NotNull(message = "时长不能为空")
    @Min(value = 1, message = "时长必须大于 0 分钟")
    @Max(value = 1440, message = "时长不能超过 1440 分钟")
    private Integer durationMin;
}