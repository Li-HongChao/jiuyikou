package com.jiuyikou.config;

import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 微信开放接口客户端（code2session / 手机号快捷验证）
 * dev 模式（app.login.dev-enabled=true）跳过真实调用，便于本地联调：
 *   - code = "dev"      → openid = "dev_" + phone
 *   - phoneCode = "dev" → 手机号 = 请求传的 phone（模拟微信手机号解析）
 * 生产：填入 appid/secret 后走真实接口；未配置时明确报错
 */
@Slf4j
@Component
public class WechatClient {

    @Value("${app.login.dev-enabled:true}")
    private boolean devEnabled;

    /**
     * 微信 code → openid
     */
    public String getOpenid(String code, String phone) {
        if (devEnabled && "dev".equals(code)) {
            return "dev_" + phone;
        }
        // 生产实现：GET https://api.weixin.qq.com/sns/jscode2session
        //   ?appid=...&secret=...&js_code={code}&grant_type=authorization_code → openid
        throw new BizException(ErrorCode.INTERNAL_ERROR, "微信登录未配置（生产需 appid/secret）");
    }

    /**
     * 微信手机号快捷验证 code → phone
     */
    public String getPhone(String phoneCode, String phone) {
        if (devEnabled && "dev".equals(phoneCode)) {
            return phone;
        }
        // 生产实现：POST https://api.weixin.qq.com/wxa/business/getuserphonenumber
        //   (access_token, {code}) → phone_info.purePhoneNumber
        throw new BizException(ErrorCode.INTERNAL_ERROR, "微信手机号获取未配置（生产需 appid/secret）");
    }
}
