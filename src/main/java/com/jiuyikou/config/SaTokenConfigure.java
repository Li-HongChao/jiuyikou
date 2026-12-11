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
 * 放行规则（白名单，默认拒绝）：
 *  1. /api/v1/auth/login、/api/v1/auth/sms-code；
 *  2. 公共食物库的两个只读接口：
 *     - GET /api/v1/food/list
 *     - GET /api/v1/food/{数字 id}
 *
 * 其余全部要求登录。新增接口默认走登录校验，避免「默认公开」的隐患。
 */
@Configuration
public class SaTokenConfigure implements WebMvcConfigurer {

    private static final String FOOD_PREFIX = "/api/v1/food/";
    private static final String FOOD_LIST = "/api/v1/food/list";

    /** 详情接口的 id 段：纯数字 */
    private static final String FOOD_DETAIL_ID_PATTERN = "\\d{1,19}";

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> SaRouter
                        .match("/api/v1/**")
                        .notMatch("/api/v1/auth/login")
                        .notMatch("/api/v1/auth/sms-code")
                        .check(r -> {
                            String path = SaHolder.getRequest().getRequestPath();
                            String method = SaHolder.getRequest().getMethod();
                            if (isPublicFoodGet(path, method)) {
                                return;
                            }
                            if (isPublicFileGet(path, method)) {
                                return;
                            }
                            StpUtil.checkLogin();
                        })))
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns("/api/v1/auth/login", "/api/v1/auth/sms-code");
    }

    /**
     * 是否允许匿名访问的公共食物库只读请求。
     * 只放行「列表」与「按数字 id 查详情」，其余（含 /food/my、/food/personal）一律不放行。
     */
    private boolean isPublicFoodGet(String path, String method) {
        if (!"GET".equalsIgnoreCase(method)) {
            return false;
        }
        if (FOOD_LIST.equals(path)) {
            return true;
        }
        if (!path.startsWith(FOOD_PREFIX)) {
            return false;
        }
        String remainder = path.substring(FOOD_PREFIX.length());
        return remainder.matches(FOOD_DETAIL_ID_PATTERN);
    }

    /**
     * 餐食图只读放行。
     * 小程序的 image 组件带不了 Authorization 头，所以这里只能匿名；
     * 真正的防线在 FileController：只接受 meal/YYYYMM/userId/32位UUID.jpg 这个形状。
     */
    private boolean isPublicFileGet(String path, String method) {
        return "GET".equalsIgnoreCase(method) && path.startsWith("/api/v1/file/meal/");
    }
}
