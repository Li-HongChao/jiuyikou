package com.jiuyikou.service;

import com.jiuyikou.dto.PromptVO;

/** 提示词服务（渐进增强，任何失败都不应阻塞主链路） */
public interface IPromptService {

    /**
     * 生成场景文案
     *
     * @param userId 用户 ID
     * @param scenes 逗号分隔的场景 code，最多 6 个
     */
    PromptVO prompts(Long userId, String scenes);
}