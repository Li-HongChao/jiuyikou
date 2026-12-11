package com.jiuyikou.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 阿里云 OSS 配置。
 *
 * 密钥只从环境变量注入（OSS_ACCESS_KEY_ID / OSS_ACCESS_KEY_SECRET），仓库里只有占位符；
 * 没配密钥时 {@link #enabled()} 为 false，上传链路整体跳过，识别功能不受影响。
 */
@Data
@Component
@ConfigurationProperties(prefix = "aliyun.oss")
public class OssProperties {

    /** 地域节点，如 oss-cn-beijing.aliyuncs.com（不带协议头） */
    private String endpoint;

    private String accessKeyId;

    private String accessKeySecret;

    private String bucketName;

    /** 去掉协议头的 endpoint，SDK 只认纯域名 */
    public String pureEndpoint() {
        if (!StringUtils.hasText(endpoint)) {
            return "";
        }
        String s = endpoint.trim();
        if (s.startsWith("https://")) {
            s = s.substring("https://".length());
        } else if (s.startsWith("http://")) {
            s = s.substring("http://".length());
        }
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    public boolean enabled() {
        return StringUtils.hasText(accessKeyId)
                && StringUtils.hasText(accessKeySecret)
                && StringUtils.hasText(bucketName)
                && StringUtils.hasText(pureEndpoint());
    }
}