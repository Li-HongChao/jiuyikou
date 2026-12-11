package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 运动记录（t_sport_record）
 *
 * 与饮食记录分表存储，汇总时由 Service 层合并口径：
 * 摄入来自 t_diet_record，消耗来自 t_sport_record。
 *
 * met 与 weight_snapshot 都是「计算时快照」——用户以后改了体重，
 * 历史记录不该被重算，否则上个月的跑步消耗会莫名其妙变。
 */
@Data
@TableName("t_sport_record")
public class SportRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private LocalDate recordDate;

    private LocalTime recordTime;

    /** 关联运动字典 ID（自定义运动为空） */
    private Long sportId;

    /** 运动名快照 */
    private String sportName;

    /** 时长（分钟） */
    private Integer durationMin;

    /** MET 快照 */
    private BigDecimal met;

    /** 计算时体重快照 kg */
    private BigDecimal weightSnapshot;

    /** 消耗 kcal（后端计算，不接受前端传入） */
    private Integer consumeKcal;

    /** 来源：manual / scan / match_dish / match_food */
    private String sourceType;

    private Long aiLogId;

    @TableLogic
    private Integer isDeleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}