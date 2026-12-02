package com.jiuyikou.service.impl;

import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.config.DevModeSwitch;
import com.jiuyikou.service.ISmsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 短信验证码实现
 * dev 模式：固定 123456；生产：接短信服务商 + Redis 存验证码（下版本实现）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmsServiceImpl implements ISmsService {

    public static final String DEV_CODE = "123456";

    private final DevModeSwitch devMode;

    @Override
    public void sendCode(String phone) {
        if (devMode.isActive()) {
            log.info("[dev] 短信验证码 {} → {}", DEV_CODE, phone);
            return;
        }
        // 生产实现：调用短信服务商发送，验证码写 Redis（key: sms:code:{phone}，5min 过期）
        throw new BizException(ErrorCode.INTERNAL_ERROR, "短信服务未配置");
    }

    @Override
    public void verify(String phone, String smsCode) {
        if (devMode.isActive()) {
            if (smsCode == null || !DEV_CODE.equals(smsCode)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "验证码错误");
            }
            return;
        }
        // 生产实现：比对 Redis 中的验证码（错误超 5 次锁定）
        throw new BizException(ErrorCode.INTERNAL_ERROR, "短信服务未配置");
    }
}
