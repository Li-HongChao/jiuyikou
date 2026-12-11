package com.jiuyikou.controller;

import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.BodyLogVO;
import com.jiuyikou.dto.BodyPointVO;
import com.jiuyikou.dto.BodySaveReq;
import com.jiuyikou.service.IBodyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 体重打卡接口
 *
 * 鉴权：默认拦截（不在白名单内），必须登录。
 */
@Tag(name = "体重", description = "体重曲线 / 每日打卡")
@RestController
@RequestMapping("/api/v1/body")
@RequiredArgsConstructor
public class BodyController {

    private final IBodyService bodyService;

    @Operation(summary = "查询体重记录（range = 7 / 30 / 90）")
    @GetMapping
    public Result<BodyLogVO> list(@RequestParam(required = false) Integer range) {
        return Result.ok(bodyService.list(UserContext.userId(), range));
    }

    @Operation(summary = "体重打卡（当日重复提交覆盖）")
    @PostMapping
    public Result<BodyPointVO> save(@Valid @RequestBody BodySaveReq req) {
        return Result.ok(bodyService.save(UserContext.userId(), req.getWeight()));
    }
}