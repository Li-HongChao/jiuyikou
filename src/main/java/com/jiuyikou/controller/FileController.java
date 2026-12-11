package com.jiuyikou.controller;

import com.jiuyikou.service.StorageService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * 餐食图代理出口。
 *
 * 为什么不让前端直连 OSS：bucket 所在账号开了「阻止公共访问」，直连一律 403；
 * 走这层代理后，图片地址固定为 /api/v1/file/meal/...，不依赖 bucket 的 ACL 配置。
 *
 * 鉴权取舍：小程序 image 组件带不了 Authorization 头，只能匿名放行；
 * 安全性靠 key 里的 32 位 UUID（不可枚举）+ 严格的格式校验（防路径穿越）。
 */
@RestController
@RequestMapping("/api/v1/file")
@RequiredArgsConstructor
public class FileController {

    private static final String PREFIX = "/api/v1/file/";

    /** meal/202612/3/32位hex.jpg，只认这个形状 */
    private static final String KEY_PATTERN = "meal/\\d{6}/\\d{1,19}/[0-9a-f]{32}\\.jpg";

    private final StorageService storageService;

    @GetMapping("/**")
    public ResponseEntity<byte[]> get(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (!uri.startsWith(PREFIX)) {
            return ResponseEntity.notFound().build();
        }
        String key = uri.substring(PREFIX.length());
        if (!key.matches(KEY_PATTERN)) {
            return ResponseEntity.notFound().build();
        }

        byte[] data = storageService.download(key);
        if (data == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic())
                .body(data);
    }
}