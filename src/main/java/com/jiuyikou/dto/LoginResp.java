package com.jiuyikou.dto;

import lombok.Data;

/**
 * 登录响应（对齐契约 4.1.1）
 */
@Data
public class LoginResp {

    /** Bearer accessToken（Sa-Token 签发，有效期 7 天） */
    private String accessToken;

    private UserBrief user;

    @Data
    public static class UserBrief {
        private Long id;
        private String nickname;
        private String mode;
    }
}
