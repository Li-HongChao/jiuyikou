package com.jiuyikou.common;

import lombok.Getter;

/**
 * 错误码（对齐 API 契约 2.4）
 */
@Getter
public enum ErrorCode {

    SUCCESS(0, "ok"),
    BAD_REQUEST(40000, "参数错误"),
    UNAUTHORIZED(40100, "未登录"),
    TOKEN_EXPIRED(40101, "登录已过期"),
    FORBIDDEN(40300, "无权限"),
    NOT_FOUND(40400, "资源不存在"),
    CONFLICT(40900, "数据冲突"),
    INTERNAL_ERROR(50000, "服务内部错误"),
    AI_UNAVAILABLE(50300, "AI 服务暂时不可用");

    private final int code;
    private final String msg;

    ErrorCode(int code, String msg) {
        this.code = code;
        this.msg = msg;
    }
}
