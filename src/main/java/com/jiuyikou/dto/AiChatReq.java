package com.jiuyikou.dto;

import lombok.Data;

import java.util.List;

/**
 * AI 问答请求
 *
 * 只传 message 也能用：服务端会把用户档案与当日饮食数据注入系统提示词，
 * 前端不需要自己拼上下文；history 是「多轮对话」的可选补充。
 */
@Data
public class AiChatReq {

    /** 当前提问，必填，1-500 字 */
    private String message;

    /**
     * 历史对话（可选），按时间正序排列，服务端只取最近 10 条。
     * role 只认 user / assistant，其他角色会被丢弃。
     */
    private List<AiChatTurn> history;

    /**
     * 是否注入个性化上下文（档案 + 今日摄入），默认 true。
     * 关掉可以省 token，但回答会变成通用建议。
     */
    private Boolean withContext;
}