package com.jiuyikou.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiuyikou.common.BizException;
import com.jiuyikou.common.ErrorCode;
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
 * 登录实现：
 *   wechat 通道：code→openid、phoneCode→phone，手机号命中同一账号并绑定 openid
 *   phone  通道：短信验证码校验后按手机号登录/注册
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements IAuthService {

    private final UserMapper userMapper;
    private final WechatClient wechatClient;
    private final ISmsService smsService;

    @Override
    public LoginResp login(LoginReq req) {
        String phone;
        String openid = null;

        switch (req.getLoginType()) {
            case "wechat" -> {
                if (!StringUtils.hasText(req.getCode()) || !StringUtils.hasText(req.getPhoneCode())) {
                    throw new BizException(ErrorCode.BAD_REQUEST, "微信登录缺少 code/phoneCode");
                }
                openid = wechatClient.getOpenid(req.getCode(), req.getPhone());
                phone = wechatClient.getPhone(req.getPhoneCode(), req.getPhone());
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

        if (!StringUtils.hasText(phone)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "手机号不能为空");
        }

        User user = findUserByPhone(phone);
        if (user == null) {
            user = createUser(phone, openid, req.getNickname(), req.getAvatarUrl());
            log.info("新用户注册: id={}, phone={}, openid={}", user.getId(), user.getPhone(), user.getOpenid());
        } else if (openid != null && !StringUtils.hasText(user.getOpenid())) {
            // 同手机号命中：绑定微信 openid（同一账号，不新建）
            user.setOpenid(openid);
            userMapper.updateById(user);
            log.info("微信 openid 绑定已有账号: userId={}", user.getId());
        }

        StpUtil.login(user.getId());
        return buildResp(user);
    }

    private User findUserByPhone(String phone) {
        return userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, phone)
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
        LoginResp.UserBrief brief = new LoginResp.UserBrief();
        brief.setId(user.getId());
        brief.setNickname(user.getNickname());
        brief.setMode(user.getMode());
        resp.setUser(brief);
        return resp;
    }
}
