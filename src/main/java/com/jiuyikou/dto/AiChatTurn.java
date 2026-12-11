package com.jiuyikou.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 一轮历史对话（只承载 content，不带时间戳——模型不需要） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiChatTurn {

    /** user / assistant */
    private String role;

    private String content;
}