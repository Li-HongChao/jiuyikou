package com.jiuyikou.config;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 拦截器：全局默认登录校验
 *
 * 放行规则：
 *  - auth/login、auth/sms-code；
 *  - 公共食物库的 GET 查询（/api/v1/food/list、/api/v1/food/{id}）；
 * 不放行：
 *  - /api/v1/food/my（个人食材，必须有登录态）；
 *  - /api/v1/food/personal 等写方法。
 */
@Configuration
public class SaTokenConfigure implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> SaRouter
                        .match("/api/v1/**")
                        .notMatch("/api/v1/auth/login")
                        .notMatch("/api/v1/auth/sms-code")
                        .check(r -> {
                            String path = SaHolder.getRequest().getRequestPath();
                            String method = SaHolder.getRequest().getMethod();
                            // 公共食物库：GET 查询放行；/food/my 属个人数据，仍需登录
                            boolean publicFoodGet = path.startsWith("/api/v1/food/")
                                    && !path.startsWith("/api/v1/food/my")
                                    && "GET".equalsIgnoreCase(method);
                            if (publicFoodGet) {
                                return;
                            }
                            StpUtil.checkLogin();
                        })))
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns("/api/v1/auth/login", "/api/v1/auth/sms-code");
    }
}
