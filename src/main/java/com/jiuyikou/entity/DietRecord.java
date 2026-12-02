package com.jiuyikou.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 饮食主记录（t_diet_record）
 *
 * 功能：一句话饮食记录的主表，一条记录绑定「用户 + 日期 + 餐次」，同一天允许多条。
 * 对应软需：4.2 饮食记录模块（P0）。
 */
@Data
@TableName("t_diet_record")
public class DietRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 记录日期（新增后不可修改，录错请删除重录） */
    private LocalDate recordDate;

    /** 记录时间（可修改） */
    private LocalTime recordTime;

    /** 餐次：breakfast / lunch / dinner / snack */
    private String mealType;

    /** 加餐子标签：snack / fruit / drink（仅加餐使用，可空） */
    private String snackTag;

    /** 来源：manual / scan / match_dish / match_food */
    private String sourceType;

    /** 记录名称（如「宫保鸡丁」） */
    private String name;

    /** 总热量 kcal（后端按明细求和，不接受前端传入） */
    private Integer totalKcal;

    /** 识别原图 URL（拍照识别预留） */
    private String imageUrl;

    /** 关联 AI 调用日志 ID（预留） */
    private Long aiLogId;

    /** 软删除：0否 / 1是 */
    @TableLogic
    private Integer isDeleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
