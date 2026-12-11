package com.jiuyikou.service.impl;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.ObjectMetadata;
import com.jiuyikou.config.OssProperties;
import com.jiuyikou.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 阿里云 OSS 实现。
 *
 * 客户端懒创建：没配密钥时整条链路静默跳过，不能让「没图床」把识别功能拖死。
 * 上传失败也只记日志返回 null——图片是附加价值，不是识别的必要条件。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OssStorageService implements StorageService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    /** 对外路径前缀，和 FileController 的映射保持一致 */
    private static final String PUBLIC_PREFIX = "/api/v1/file/";

    private final OssProperties props;

    private volatile OSS client;

    @Override
    public boolean enabled() {
        return props.enabled();
    }

    @Override
    public String uploadMeal(Long userId, byte[] jpeg) {
        if (!enabled() || jpeg == null || jpeg.length == 0) {
            return null;
        }
        String key = buildKey(userId);
        try {
            ObjectMetadata meta = new ObjectMetadata();
            meta.setContentLength(jpeg.length);
            meta.setContentType("image/jpeg");
            // 图片内容不会变，让客户端长缓存，回看时不重复拉流
            meta.setCacheControl("public, max-age=31536000");
            client().putObject(props.getBucketName(), key, new ByteArrayInputStream(jpeg), meta);
            log.info("[oss] 上传成功 userId={} key={} bytes={}", userId, key, jpeg.length);
            return PUBLIC_PREFIX + key;
        } catch (Exception e) {
            log.warn("[oss] 上传失败 userId={} key={}: {}", userId, key, e.getMessage());
            return null;
        }
    }

    @Override
    public boolean isOwnPath(String path) {
        // 图床没开就别收图路径：收了也读不出来，只会给前端一个必然 404 的地址
        if (!enabled() || !StringUtils.hasText(path)) {
            return false;
        }
        String p = path.trim();
        return p.startsWith(PUBLIC_PREFIX + "meal/") && p.endsWith(".jpg");
    }

    @Override
    public byte[] download(String key) {
        if (!enabled() || !StringUtils.hasText(key)) {
            return null;
        }
        try (OSSObject obj = client().getObject(props.getBucketName(), key);
             InputStream in = obj.getObjectContent()) {
            return in.readAllBytes();
        } catch (Exception e) {
            log.warn("[oss] 读取失败 key={}: {}", key, e.getMessage());
            return null;
        }
    }

    private OSS client() {
        OSS c = client;
        if (c == null) {
            synchronized (this) {
                c = client;
                if (c == null) {
                    c = new OSSClientBuilder().build(
                            props.pureEndpoint(), props.getAccessKeyId(), props.getAccessKeySecret());
                    client = c;
                }
            }
        }
        return c;
    }

    /** meal/202612/3/8f3c....jpg：按月分目录，既方便按前缀清理，也避免单目录文件过多 */
    private String buildKey(Long userId) {
        return "meal/" + LocalDate.now().format(MONTH) + "/" + userId + "/"
                + UUID.randomUUID().toString().replace("-", "") + ".jpg";
    }
}