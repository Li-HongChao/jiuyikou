package com.jiuyikou.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 三端统一登录请求（对齐 API 契约 v1.2 + 个人主体两步登录）
 *
 * 微信登录有三种形态，走同一个入口：
 *   1. 静默登录：code（第一步，只换 openid）
 *      → 库里已有该 openid：直接发 token；
 *      → 库里没有：返回 needBindPhone + bindTicket，进第二步。
 *   2. 绑定手机号：bindTicket + phone + smsCode（第二步，建号/绑号）
 *   3. 手机号快捷验证：code + phoneCode（仅非个人主体；个人主体拿不到 phoneCode）
 *
 * loginType=phone：phone + smsCode（dev 模式验证码固定 123456）
 */
@Data
public class LoginReq {

    /** 登录通道：wechat / phone */
    @jakarta.validation.constraints.NotBlank(message = "loginType 必填")
    private String loginType;

    /** 微信 wx.login 临时凭证（wechat 第一步必填；dev 模式传 "dev"） */
    private String code;

    /**
     * 微信 getPhoneNumber 手机号快捷验证 code（可选）。
     * 个人主体小程序拿不到，传了也会被明确拒绝——不要把它当必填。
     */
    private String phoneCode;

    /**
     * 绑定手机号的临时凭证（wechat 第二步必填）。
     * 由第一步 needBindPhone 的响应下发，5 分钟有效、成功后销毁。
     */
    private String bindTicket;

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
