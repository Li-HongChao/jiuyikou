package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 拍照识别结果：识别出的食材 + 合计热量 + 一句提示 + 能不能吃的结论 + 压缩后图片地址 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiScanVO {

    private List<AiItemVO> items;

    /** 合计热量（服务端求和，不信任模型给的 total） */
    private Integer total;

    private String tip;

    /** 由服务端规则算出；缺目标或计算异常时为 null */
    private ScanVerdictVO verdict;

    /**
     * 压缩后餐食图的 https 地址（存 OSS）。
     * 未配置图床或上传失败时为 null——识别结果照常返回，前端只是没有图可展示。
     */
    private String imageUrl;

    /** 保留 4 参构造：不需要图片地址的调用点（如无图识别路径） */
    public AiScanVO(List<AiItemVO> items, Integer total, String tip, ScanVerdictVO verdict) {
        this(items, total, tip, verdict, null);
    }

    /** 保留 3 参构造，兼容内部解析阶段 */
    public AiScanVO(List<AiItemVO> items, Integer total, String tip) {
        this(items, total, tip, null, null);
    }
}