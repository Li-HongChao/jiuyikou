package com.jiuyikou.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 逻辑过期异步重建线程池。
 * 单独建池是为了和业务线程隔离，并让线程名（cache-rebuild-N）可识别。
 * 拒绝策略用 Abort：池满时让调用方 catch 后释放锁、保留旧值，不能把重建压回业务线程。
 */
@Configuration
public class CacheRebuildConfig {

    @Bean(name = "cacheRebuildExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor cacheRebuildExecutor() {
        AtomicInteger seq = new AtomicInteger(1);

        return new ThreadPoolExecutor(
                2,
                4,
                60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(256),
                r -> {
                    Thread t = new Thread(r, "cache-rebuild-" + seq.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
    }
}
