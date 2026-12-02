package com.jiuyikou.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 三端统一登录请求（对齐 API 契约 v1.2）
 * loginType=wechat：code + phoneCode 必填（dev 模式传 "dev"）
 * loginType=phone ：phone + smsCode 必填（dev 模式固定 123456）
 */
@Data
public class LoginReq {

    /** 登录通道：wechat / phone */
    @jakarta.validation.constraints.NotBlank(message = "loginType 必填")
    private String loginType;

    /** 微信 wx.login 临时凭证（wechat 必填；dev 模式传 "dev"） */
    private String code;

    /** 微信 getPhoneNumber 手机号快捷验证 code（wechat 必填；dev 模式传 "dev"） */
    private String phoneCode;

    /** 手机号（phone 必填；dev 模式 wechat 联调可传，作为模拟手机号）；可空，非空时校验格式 */
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    /** 短信验证码（phone 必填；dev 模式固定 123456） */
    private String smsCode;

    /** 首次登录建号可选，最长 32 字符 */
    @jakarta.validation.constraints.Size(max = 32, message = "昵称不能超过 32 个字符")
    private String nickname;

    /** 首次登录建号可选，最长 512 字符 */
    @jakarta.validation.constraints.Size(max = 512, message = "头像地址过长")
    private String avatarUrl;
}
