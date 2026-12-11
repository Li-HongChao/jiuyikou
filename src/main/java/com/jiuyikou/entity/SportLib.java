package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 运动字典（t_sport_lib）
 *
 * 8 项预置运动的 MET 值由 V1 迁移的种子数据写入，是运动消耗计算的口径来源。
 */
@Data
@TableName("t_sport_lib")
public class SportLib {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String sportName;

    /** 分类（有氧/无氧，可空） */
    private String category;

    /** MET 代谢当量 */
    private BigDecimal met;

    private Integer isEnable;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}