package com.jiuyikou.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 微信开放接口客户端（code2session / 手机号快捷验证）
 *
 * 两条链路分工不同：
 *   - code2session：wx.login 的 code → openid。**不涉及主体类型，个人主体也能用**，是所有小程序登录的基础；
 *   - getPhoneNumber：wx.getPhoneNumber 的 code → 手机号。**仅非个人主体且已认证可用**，
 *     个人主体拿不到 phoneCode，只能走「openid 登录 + 短信验证码绑手机号」。
 *
 * dev 模式（app.login.dev-enabled=true 且 profile=dev）跳过真实调用：
 *   - code = "dev"      → openid = "dev_" + phone
 *   - phoneCode = "dev" → 手机号 = 请求传的 phone
 *
 * 配置来源：appid 走 app.login.wechat.appid（默认值即本项目 appid），
 * AppSecret 只从环境变量 APP_SECRET 读——不进仓库、不打日志。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WechatClient {

    private static final String JSCODE2SESSION = "https://api.weixin.qq.com/sns/jscode2session";

    /** 复用同一个客户端：code2session 是登录主链路上的同步调用，不能每次新建连接池 */
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    private static final ObjectMapper JSON = new ObjectMapper();

    private final DevModeSwitch devMode;

    @Value("${app.login.wechat.appid:}")
    private String appid;

    @Value("${app.login.wechat.secret:}")
    private String secret;

    /**
     * 微信 code → openid
     */
    public String getOpenid(String code, String phone) {
        if (devMode.isActive() && "dev".equals(code)) {
            return "dev_" + phone;
        }
        if (!StringUtils.hasText(appid) || !StringUtils.hasText(secret)) {
            // 未配置时明确告诉调用方怎么配，而不是抛 50000 让人去翻日志
            throw new BizException(ErrorCode.INTERNAL_ERROR,
                    "微信登录未配置：请设置环境变量 APP_SECRET（本地联调可用 code=dev）");
        }

        // 注意：这个 URL 带 secret，绝对不能打日志
        String url = JSCODE2SESSION
                + "?appid=" + appid
                + "&secret=" + secret
                + "&js_code=" + code
                + "&grant_type=authorization_code";

        JsonNode node = httpGet(url);
        int errcode = node.path("errcode").asInt(0);
        String openid = node.path("openid").asText("");
        if (errcode != 0 || !StringUtils.hasText(openid)) {
            String errmsg = node.path("errmsg").asText("");
            log.warn("[wechat] code2session 失败 errcode={} errmsg={} appid={}", errcode, errmsg, appid);
            throw new BizException(ErrorCode.BAD_REQUEST, describeError(errcode, errmsg));
        }
        return openid;
    }

    /**
     * 微信手机号快捷验证 code → phone
     * 个人主体小程序没有这个能力（组件不展示 / 接口报错），所以本项目主流程不依赖它。
     */
    public String getPhone(String phoneCode, String phone) {
        if (devMode.isActive() && "dev".equals(phoneCode)) {
            return phone;
        }
        // 生产实现：POST https://api.weixin.qq.com/wxa/business/getuserphonenumber
        //   (access_token, {code}) → phone_info.purePhoneNumber；需要 access_token 管理（Redis 缓存 2h）
        throw new BizException(ErrorCode.BAD_REQUEST,
                "当前小程序未开通手机号快捷验证（个人主体不支持），请使用「微信登录 + 短信验证码绑定手机号」");
    }

    private JsonNode httpGet(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "微信接口异常：HTTP " + resp.statusCode());
            }
            return JSON.readTree(resp.body());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[wechat] 调用微信接口失败: {}", e.getMessage());
            throw new BizException(ErrorCode.INTERNAL_ERROR, "微信接口不可达，请稍后重试");
        }
    }

    /** 微信错误码转人话：排错时能一眼看出是配置问题还是 code 问题 */
    private String describeError(int errcode, String errmsg) {
        return switch (errcode) {
            case -1 -> "微信系统繁忙（-1），请稍后重试";
            case 40013 -> "微信 appid 无效（40013），请检查 WECHAT_APPID 配置";
            case 40029 -> "微信登录 code 无效（40029），请重新发起登录";
            case 40125 -> "微信 AppSecret 无效（40125），请检查环境变量 APP_SECRET";
            case 40163 -> "微信登录 code 已被使用（40163），请重新发起登录";
            case 45011 -> "微信登录过于频繁（45011），请稍后重试";
            default -> "微信登录失败（errcode=" + errcode + "）：" + errmsg;
        };
    }
}
