package com.jiuyikou.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger / OpenAPI 配置（开发期查看接口：/swagger-ui.html）
 */
@Configuration
public class SwaggerConfig {

    @Bean
    public OpenAPI jiuyikouOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("就一口 API")
                .description("减脂饮食记录小程序 · 三端共用接口契约（微信小程序 / H5 / App）\n"
                        + "接口版本 v1.0，详见仓库 docs/API.md")
                .version("v1.0"));
    }
}
