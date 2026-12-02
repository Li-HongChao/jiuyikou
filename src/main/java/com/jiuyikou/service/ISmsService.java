package com.jiuyikou.service;

/**
 * 短信验证码服务
 * dev 模式（app.login.dev-enabled=true）：固定验证码 123456，不真发短信
 * 生产：接短信服务商（阿里云/腾讯云），验证码存 Redis 5 分钟
 */
public interface ISmsService {

    /** 发送验证码 */
    void sendCode(String phone);

    /** 校验验证码 */
    void verify(String phone, String smsCode);
}
