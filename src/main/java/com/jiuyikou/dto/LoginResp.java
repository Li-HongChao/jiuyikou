package com.jiuyikou.dto;

import lombok.Data;

/**
 * 登录响应（对齐契约 4.1.1）
 */
@Data
public class LoginResp {

    /** Bearer accessToken（Sa-Token 签发，有效期 7 天）；needBindPhone=true 时为 null */
    private String accessToken;

    /** 用户简要信息；needBindPhone=true 时为 null */
    private UserBrief user;

    /**
     * 是否需要先绑定手机号（个人主体小程序的必经步骤）。
     * true 表示 openid 已换取成功但库里没有对应账号，前端应引导用户输入手机号 + 短信验证码，
     * 然后带 bindTicket 重新调登录接口。
     */
    private Boolean needBindPhone;

    /** 绑定凭证，仅 needBindPhone=true 时返回；5 分钟有效、一次性 */
    private String bindTicket;

    @Data
    public static class UserBrief {
        private Long id;
        private String nickname;
        private String mode;
    }
}
