package com.jiuyikou.config;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 登录绑定凭证（bindTicket）存储。
 *
 * 为什么需要它：个人主体小程序拿不到手机号，登录必然分两步——
 *   第一步 wx.login → code2session 拿到 openid，库里没这个 openid 就先不发 token；
 *   第二步 用户填手机号 + 短信验证码，把 openid 和手机号绑成同一个账号。
 *
 * 两步之间不能把 openid 直接回给前端（前端可伪造），所以发一个随机 ticket，
 * openid 存 Redis：5 分钟、一次性、用完即删。
 */
@Component
@RequiredArgsConstructor
public class BindTicketStore {

    private static final String KEY_PREFIX = "auth:bind:";
    private static final long TTL_SECONDS = 300;

    private final StringRedisTemplate redisTemplate;

    /** 签发凭证：openid 只存在服务端 */
    public String issue(String openid) {
        String ticket = UUID.randomUUID().toString().replace("-", "");
        redisTemplate.opsForValue().set(KEY_PREFIX + ticket, openid, TTL_SECONDS, TimeUnit.SECONDS);
        return ticket;
    }

    /**
     * 读取凭证（不删除）。
     * 故意不在读取时就删：短信码填错时用户要能重试，删早了就得重新 wx.login。
     * 真正的「一次性」由 login 成功后调用 {@link #remove(String)} 保证。
     */
    public String read(String ticket) {
        if (!StringUtils.hasText(ticket)) {
            return null;
        }
        return redisTemplate.opsForValue().get(KEY_PREFIX + ticket);
    }

    /** 绑定成功后销毁凭证，重放同一个 ticket 拿不到 openid */
    public void remove(String ticket) {
        if (StringUtils.hasText(ticket)) {
            redisTemplate.delete(KEY_PREFIX + ticket);
        }
    }
}
