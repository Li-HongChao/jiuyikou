package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 体重曲线上的一个点 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BodyPointVO {

    private LocalDate date;

    private BigDecimal weight;
}