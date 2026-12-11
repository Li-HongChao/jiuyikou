package com.jiuyikou.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.jiuyikou.common.Result;
import com.jiuyikou.common.UserContext;
import com.jiuyikou.dto.LoginReq;
import com.jiuyikou.dto.LoginResp;
import com.jiuyikou.dto.SmsCodeReq;
import com.jiuyikou.dto.UserVO;
import com.jiuyikou.service.IAuthService;
import com.jiuyikou.service.ISmsService;
import com.jiuyikou.service.IUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口（三端统一登录）
 */
@Tag(name = "认证", description = "登录 / 验证码 / 当前用户")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final IAuthService authService;
    private final IUserService userService;
    private final ISmsService smsService;

    @Operation(summary = "三端统一登录（微信 openid / 手机号+验证码，自动注册）")
    @PostMapping("/login")
    public Result<LoginResp> login(@Valid @RequestBody LoginReq req) {
        return Result.ok(authService.login(req));
    }

    @Operation(summary = "发送短信验证码（dev 模式固定 123456）")
    @PostMapping("/sms-code")
    public Result<Void> smsCode(@Valid @RequestBody SmsCodeReq req) {
        smsService.sendCode(req.getPhone());
        return Result.ok();
    }

    @Operation(summary = "当前用户档案")
    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.ok(userService.me(UserContext.userId()));
    }

    /**
     * 退出登录：把服务端会话踢掉。
     *
     * 只清前端本地 token 是不够的——Sa-Token 的 token 有效期 7 天，
     * 客户端删了本地副本，服务端那份仍然能通过校验（比如被复制走的 token）。
     * 所以登出必须让服务端主动失效。
     */
    @Operation(summary = "退出登录（服务端会话失效）")
    @PostMapping("/logout")
    public Result<Void> logout() {
        StpUtil.logout();
        return Result.ok();
    }
}
