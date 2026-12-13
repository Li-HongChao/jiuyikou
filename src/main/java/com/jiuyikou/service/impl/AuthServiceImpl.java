package com.jiuyikou.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
import com.jiuyikou.config.BindTicketStore;
import com.jiuyikou.config.WechatClient;
import com.jiuyikou.dto.LoginReq;
import com.jiuyikou.dto.LoginResp;
import com.jiuyikou.entity.User;
import com.jiuyikou.mapper.UserMapper;
import com.jiuyikou.service.IAuthService;
import com.jiuyikou.service.ISmsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 登录实现。
 *
 * 账号模型不变：手机号 = 账号主标识（唯一），微信 openid = 登录凭证（可空）。
 *
 * wechat 通道分两步（个人主体小程序的唯一可行路径）：
 *   第一步：wx.login → code → code2session 拿 openid
 *     · 命中已有 openid → 直接发 token（老用户零点击登录）
 *     · 未命中 → 返回 needBindPhone + bindTicket，不发 token
 *   第二步：bindTicket + phone + smsCode → 校验短信码 → 手机号命中则绑 openid，否则建号 → 发 token
 *
 * 非个人主体（企业/已认证）可传 phoneCode 走一步到位的手机号快捷验证，逻辑与老版本一致。
 * phone 通道（App / H5）：手机号 + 短信验证码。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements IAuthService {

    private final UserMapper userMapper;
    private final WechatClient wechatClient;
    private final ISmsService smsService;
    private final BindTicketStore bindTicketStore;

    @Override
    public LoginResp login(LoginReq req) {
        String phone = null;
        String openid = null;

        switch (req.getLoginType()) {
            case "wechat" -> {
                if (StringUtils.hasText(req.getBindTicket())) {
                    // ---------- 第二步：绑定手机号建号 ----------
                    openid = bindTicketStore.read(req.getBindTicket());
                    if (!StringUtils.hasText(openid)) {
                        throw new BizException(ErrorCode.BAD_REQUEST, "绑定凭证已失效，请重新进入小程序登录");
                    }
                    if (!StringUtils.hasText(req.getPhone()) || !StringUtils.hasText(req.getSmsCode())) {
                        throw new BizException(ErrorCode.BAD_REQUEST, "请填写手机号与短信验证码");
                    }
                    smsService.verify(req.getPhone(), req.getSmsCode());
                    phone = req.getPhone();
                } else {
                    // ---------- 第一步：静默登录，只换 openid ----------
                    if (!StringUtils.hasText(req.getCode())) {
                        throw new BizException(ErrorCode.BAD_REQUEST, "微信登录缺少 code");
                    }
                    openid = wechatClient.getOpenid(req.getCode(), req.getPhone());
                    // 非个人主体才会走到这里；个人主体拿不到 phoneCode
                    if (StringUtils.hasText(req.getPhoneCode())) {
                        phone = wechatClient.getPhone(req.getPhoneCode(), req.getPhone());
                    }
                }
            }
            case "phone" -> {
                if (!StringUtils.hasText(req.getPhone()) || !StringUtils.hasText(req.getSmsCode())) {
                    throw new BizException(ErrorCode.BAD_REQUEST, "手机号登录缺少 phone/smsCode");
                }
                smsService.verify(req.getPhone(), req.getSmsCode());
                phone = req.getPhone();
            }
            default -> throw new BizException(ErrorCode.BAD_REQUEST, "loginType 仅支持 wechat/phone");
        }

        // 拿到 openid 但没拿到手机号：先按 openid 找账号，找不到就下发绑定凭证
        if (StringUtils.hasText(openid) && !StringUtils.hasText(phone)) {
            User byOpenid = findUserByOpenid(openid);
            if (byOpenid != null) {
                StpUtil.login(byOpenid.getId());
                return buildResp(byOpenid);
            }
            return needBindPhone(openid);
        }

        if (!StringUtils.hasText(phone)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "手机号不能为空");
        }

        User user = findUserByPhone(phone);
        if (user == null) {
            user = createUser(phone, openid, req.getNickname(), req.getAvatarUrl());
            log.info("新用户注册: id={}, phone={}, openid={}", user.getId(), user.getPhone(), user.getOpenid());
        } else if (StringUtils.hasText(openid) && !StringUtils.hasText(user.getOpenid())) {
            // 同手机号命中：绑定微信 openid（同一账号，不新建）
            user.setOpenid(openid);
            userMapper.updateById(user);
            log.info("微信 openid 绑定已有账号: userId={}", user.getId());
        }

        // 绑定成功后销毁凭证，同一个 ticket 重放拿不到 openid
        bindTicketStore.remove(req.getBindTicket());

        StpUtil.login(user.getId());
        return buildResp(user);
    }

    /** openid 未命中账号 → 不发 token，让前端引导用户绑手机号 */
    private LoginResp needBindPhone(String openid) {
        LoginResp resp = new LoginResp();
        resp.setNeedBindPhone(true);
        resp.setBindTicket(bindTicketStore.issue(openid));
        return resp;
    }

    private User findUserByPhone(String phone) {
        return userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, phone)
                .last("limit 1"));
    }

    private User findUserByOpenid(String openid) {
        return userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getOpenid, openid)
                .last("limit 1"));
    }

    private User createUser(String phone, String openid, String nickname, String avatarUrl) {
        User user = new User();
        user.setPhone(phone);
        user.setOpenid(openid);
        user.setNickname(StringUtils.hasText(nickname) ? nickname : "就一口用户");
        user.setAvatarUrl(avatarUrl);
        user.setGender(0);
        user.setMode("standard");
        user.setStatus(1);
        userMapper.insert(user);
        return user;
    }

    private LoginResp buildResp(User user) {
        LoginResp resp = new LoginResp();
        resp.setAccessToken(StpUtil.getTokenValue());
        resp.setNeedBindPhone(false);
        LoginResp.UserBrief brief = new LoginResp.UserBrief();
        brief.setId(user.getId());
        brief.setNickname(user.getNickname());
        brief.setMode(user.getMode());
        resp.setUser(brief);
        return resp;
    }
}
