package com.jiuyikou.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Web 配置：CORS（H5 端跨域）+ 本地图片静态映射（开发期，/uploads/**）
 * 生产环境将上传实现切换为对象存储（OSS/COS），接口契约不变
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private static final String UPLOAD_DIR = "uploads";

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/v1/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path dir = Paths.get(UPLOAD_DIR);
        try {
            Files.createDirectories(dir);
        } catch (Exception ignored) {
            // 目录创建失败时静态映射仍可注册，写入时再报错
        }
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:" + dir.toAbsolutePath() + "/");
    }
}
