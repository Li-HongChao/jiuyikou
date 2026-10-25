package com.jiuyikou.common;

import cn.dev33.satoken.stp.StpUtil;

/**
 * 当前登录用户上下文（统一取法，避免散落 StpUtil 调用）
 */
public final class UserContext {

    private UserContext() {
    }

    /** 当前登录用户 ID（需先通过鉴权） */
    public static Long userId() {
        return StpUtil.getLoginIdAsLong();
    }
}
