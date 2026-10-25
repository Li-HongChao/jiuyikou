package com.jiuyikou.service;

import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 短信验证码服务
 * dev 模式（app.login.dev-enabled=true）：固定验证码 123456，不真发短信
 * 生产：接短信服务商（阿里云/腾讯云），验证码存 Redis 5 分钟
 */
@Slf4j
@Service
public class SmsService {

    public static final String DEV_CODE = "123456";

    @Value("${app.login.dev-enabled:true}")
    private boolean devEnabled;

    /** 发送验证码 */
    public void sendCode(String phone) {
        if (devEnabled) {
            log.info("[dev] 短信验证码 {} → {}", DEV_CODE, phone);
            return;
        }
        // 生产实现：调用短信服务商发送，验证码写 Redis（key: sms:code:{phone}，5min 过期）
        throw new BizException(ErrorCode.INTERNAL_ERROR, "短信服务未配置");
    }

    /** 校验验证码 */
    public void verify(String phone, String smsCode) {
        if (devEnabled) {
            if (smsCode == null || !DEV_CODE.equals(smsCode)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "验证码错误");
            }
            return;
        }
        // 生产实现：比对 Redis 中的验证码（错误超 5 次锁定）
        throw new BizException(ErrorCode.INTERNAL_ERROR, "短信服务未配置");
    }
}
