package com.jiuyikou.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger / OpenAPI 配置（开发期查看接口：/swagger-ui.html）
 *
 * 鉴权说明：配置 Authorization 的 Bearer 方案后，
 * Swagger UI 右上角会出现「Authorize」按钮，填入登录拿到的 token 即可全局生效。
 */
@Configuration
public class SwaggerConfig {

    /** 鉴权方案名，需与 SecurityRequirement 引用保持一致 */
    private static final String SECURITY_SCHEME_NAME = "Authorization";

    @Bean
    public OpenAPI jiuyikouOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("就一口 API")
                        .description("减脂饮食记录小程序 · 三端共用接口契约（微信小程序 / H5 / App）\n"
                                + "接口版本 v1.0，详见仓库 docs/API.md")
                        .version("v1.0"))
                // 定义 Bearer 鉴权方案：请求头 Authorization: Bearer <token>
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME_NAME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("uuid")
                                .in(SecurityScheme.In.HEADER)
                                .name(SECURITY_SCHEME_NAME)
                                .description("登录接口返回的 accessToken。只粘贴 token 本身，不要带 Bearer 前缀")))
                // 全局应用鉴权：所有接口默认带该请求头
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME));
    }
}
