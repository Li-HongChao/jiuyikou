package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 拍照识别结果：识别出的食材 + 合计热量 + 一句提示 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiScanVO {

    private List<AiItemVO> items;

    /** 合计热量（服务端求和，不信任模型给的 total） */
    private Integer total;

    private String tip;
}