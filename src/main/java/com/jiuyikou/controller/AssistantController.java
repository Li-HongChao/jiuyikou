package com.jiuyikou.controller;

import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.PromptVO;
import com.jiuyikou.service.IPromptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 提示词接口
 *
 * 前端约定：页面 onShow 时并行请求，失败静默隐藏插槽，绝不阻塞主数据渲染。
 */
@Tag(name = "提示词", description = "按执行模式生成页面文案（渐进增强）")
@RestController
@RequestMapping("/api/v1/assistant")
@RequiredArgsConstructor
public class AssistantController {

    private final IPromptService promptService;

    @Operation(summary = "获取场景提示词（scenes 逗号分隔，最多 6 个）")
    @GetMapping("/prompts")
    public Result<PromptVO> prompts(@RequestParam(required = false) String scenes) {
        return Result.ok(promptService.prompts(UserContext.userId(), scenes));
    }
}