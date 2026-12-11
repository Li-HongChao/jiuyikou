package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 问答响应
 *
 * 带上 token 用量不是为了给前端看，是为了将来做额度统计时不用再改接口——
 * 客户端拿到就能直接记账，服务端也算有了第一手数据。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiChatVO {

    /** 模型回答 */
    private String reply;

    /** 输入 token（含系统提示词与历史） */
    private Integer promptTokens;

    /** 输出 token（关闭思考模式后应是个位数到几百） */
    private Integer completionTokens;

    /** 实际使用的模型名，便于排查是不是配置没生效 */
    private String model;

    /** 本次是否注入了个性化上下文 */
    private Boolean contextUsed;
}