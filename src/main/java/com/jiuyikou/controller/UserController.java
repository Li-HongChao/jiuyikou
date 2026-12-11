package com.jiuyikou.controller;

import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.ProfileUpdateReq;
import com.jiuyikou.dto.UserVO;
import com.jiuyikou.service.IUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户接口
 */
@Tag(name = "用户", description = "档案更新（TDEE 重算）")
@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserController {

    private final IUserService userService;

    @Operation(summary = "更新档案（传什么改什么；身高/体重/活动水平变更触发 TDEE 重算）")
    @PutMapping("/profile")
    public Result<UserVO> updateProfile(@Valid @RequestBody ProfileUpdateReq req) {
        return Result.ok(userService.updateProfile(UserContext.userId(), req));
    }

    @Operation(summary = "按当前档案重算目标摄入（显式动作，不会自动触发）")
    @PostMapping("/recalc-goal")
    public Result<UserVO> recalcGoal() {
        return Result.ok(userService.recalcGoal(UserContext.userId()));
    }
}
