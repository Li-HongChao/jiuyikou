package com.jiuyikou.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 运动字典项 */
@Data
public class SportLibVO {

    private Long id;

    private String sportName;

    private String category;

    private BigDecimal met;
}