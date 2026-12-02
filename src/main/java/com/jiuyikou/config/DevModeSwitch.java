package com.jiuyikou.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * dev 模拟开关（安全侧判定）
 *
 * 生效条件 = 配置开启 且 当前激活的 profile 包含 dev，缺一不可。
 * 即使生产配置误写成 app.login.dev-enabled=true，代码也不会走模拟分支，
 * 只在启动日志打一条 ERROR 说明配置写错了。
 *
 * 默认值取 false：配置缺失时不允许放行（失败方向是"不能登录"，不是"随便登录"）。
 */
@Slf4j
@Component
public class DevModeSwitch {

    private final Environment environment;

    @Value("${app.login.dev-enabled:false}")
    private boolean enabled;

    public DevModeSwitch(Environment environment) {
        this.environment = environment;
    }

    /** 是否真正启用模拟：双条件 */
    public boolean isActive() {
        return enabled && isDevProfile();
    }

    private boolean isDevProfile() {
        return Arrays.asList(environment.getActiveProfiles()).contains("dev");
    }

    @PostConstruct
    void checkConfig() {
        String profiles = Arrays.toString(environment.getActiveProfiles());
        if (enabled && !isDevProfile()) {
            log.error("配置风险：app.login.dev-enabled=true 但当前 profile={} 不含 dev，已强制忽略该开关", profiles);
        } else if (enabled) {
            log.warn("dev 模拟登录已开启（profile={}）：code/phoneCode 传 \"dev\" 即放行，短信验证码固定 123456", profiles);
        }
    }
}
