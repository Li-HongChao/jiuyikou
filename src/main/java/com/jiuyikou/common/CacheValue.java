package com.jiuyikou.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 逻辑过期缓存包装体。
 *
 * Redis 里存 {"data": 业务数据, "expireAt": 逻辑过期时间戳(ms)}。
 * expireAt 过期后 key 依然存在，读方先返回旧值、再异步重建，避免过期瞬间阻塞请求。
 *
 * @param <T> 业务数据类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CacheValue<T> {

    /** 业务数据快照（可能是已逻辑过期的旧值） */
    private T data;

    /** 逻辑过期时间点，epoch 毫秒 */
    private long expireAt;
}
