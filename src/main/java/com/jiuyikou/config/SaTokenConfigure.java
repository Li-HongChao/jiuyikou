package com.jiuyikou.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 拦截器：全局默认登录校验
 *   - 拦截 /api/v1/**（业务接口）
 *   - 放行 /api/v1/auth/**（登录、验证码——SaRouter 规则 + 拦截器排除双重保障）
 * 校验失败抛 NotLoginException，由 GlobalExceptionHandler 转 40100/40101
 */
@Configuration
public class SaTokenConfigure implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> SaRouter
                        .match("/api/v1/**")
                        .notMatch("/api/v1/auth/**")
                        .check(r -> StpUtil.checkLogin())))
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns("/api/v1/auth/login", "/api/v1/auth/sms-code");
    }
}
