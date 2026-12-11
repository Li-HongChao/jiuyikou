package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 拍照识别后的「这顿能不能吃」结论
 *
 * 由服务端用当日剩余额度 + 规则算出来，不是模型写的。
 * 让模型判断会有两个问题：它不知道准确的剩余额度；它可能为了自圆其说去改识别出来的热量。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScanVerdictVO {

    /** ok 宽松 / tight 卡线 / over 超标 / unknown 缺目标 */
    private String level;

    /** 识别前的剩余额度（没设目标时为 null） */
    private Integer remainingBefore;

    /** 吃完这顿后剩余（可能为负） */
    private Integer afterMeal;

    /** 一句话结论，已带具体数字 */
    private String text;
}