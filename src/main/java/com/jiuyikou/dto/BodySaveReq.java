package com.jiuyikou.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 体重打卡请求
 *
 * 上下限与档案里的体重保持一致（30-300kg），避免同一个人在两处填出冲突的数据。
 */
@Data
public class BodySaveReq {

    @NotNull(message = "体重不能为空")
    @DecimalMin(value = "30", message = "体重不能低于 30kg")
    @DecimalMax(value = "300", message = "体重不能高于 300kg")
    private BigDecimal weight;
}