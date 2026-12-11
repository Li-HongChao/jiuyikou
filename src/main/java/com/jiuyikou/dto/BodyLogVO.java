package com.jiuyikou.dto;

import lombok.Data;

import java.util.List;

/** 体重列表响应：range 回显 + 升序点位 */
@Data
public class BodyLogVO {

    /** 查询区间天数（7/30/90） */
    private Integer range;

    private List<BodyPointVO> list;
}