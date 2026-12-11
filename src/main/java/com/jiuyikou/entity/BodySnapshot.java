package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 体重打卡快照（t_user_body_snapshot）
 *
 * 设计要点：一天一条，靠 uk_user_date 唯一索引兜底「当日重复提交覆盖」。
 * 存快照而不是只改 t_user.weight，是为了趋势图能回溯历史。
 */
@Data
@TableName("t_user_body_snapshot")
public class BodySnapshot {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 打卡日期 */
    private LocalDate snapshotDate;

    /** 体重 kg，decimal(4,1) */
    private BigDecimal weight;

    private LocalDateTime createTime;
}