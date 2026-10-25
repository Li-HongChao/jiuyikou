package com.jiuyikou.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 三端统一登录请求（对齐 API 契约 v1.2）
 * loginType=wechat：code + phoneCode 必填（dev 模式传 "dev"）
 * loginType=phone ：phone + smsCode 必填（dev 模式固定 123456）
 */
@Data
public class LoginReq {

    /** 登录通道：wechat / phone */
    @NotBlank(message = "loginType 必填")
    private String loginType;

    /** 微信 wx.login 临时凭证（wechat 必填；dev 模式传 "dev"） */
    private String code;

    /** 微信 getPhoneNumber 手机号快捷验证 code（wechat 必填；dev 模式传 "dev"） */
    private String phoneCode;

    /** 手机号（phone 必填；dev 模式 wechat 联调可传，作为模拟手机号） */
    private String phone;

    /** 短信验证码（phone 必填；dev 模式固定 123456） */
    private String smsCode;

    /** 首次登录建号可选 */
    private String nickname;

    /** 首次登录建号可选 */
    private String avatarUrl;
}
