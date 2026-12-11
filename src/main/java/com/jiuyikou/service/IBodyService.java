package com.jiuyikou.service;

import com.jiuyikou.dto.BodyLogVO;
import com.jiuyikou.dto.BodyPointVO;

import java.math.BigDecimal;

/** 体重打卡服务 */
public interface IBodyService {

    /** 查询近 N 天体重（N 仅支持 7/30/90，非法值按 7 处理） */
    BodyLogVO list(Long userId, Integer range);

    /** 打卡：同一天重复提交覆盖，并同步用户当前体重与 TDEE */
    BodyPointVO save(Long userId, BigDecimal weight);
}