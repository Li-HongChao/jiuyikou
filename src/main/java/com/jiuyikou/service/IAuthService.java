package com.jiuyikou.service;

import com.jiuyikou.dto.LoginReq;
import com.jiuyikou.dto.LoginResp;

/**
 * 认证服务：三端统一登录（微信 openid / 手机号）
 */
public interface IAuthService {

    /**
     * 登录（自动注册/绑定）
     * 账号模型：手机号 = 账号主标识；库中存在同手机号 → 登录该账号并绑定 openid；
     *           不存在 → 建号
     */
    LoginResp login(LoginReq req);
}
