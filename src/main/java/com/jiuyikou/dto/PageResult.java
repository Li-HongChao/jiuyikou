package com.jiuyikou.dto;

import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.Data;

import java.util.List;

/**
 * 通用分页结果
 *
 * 不直接暴露 MyBatis-Plus 的 IPage：IPage 的 pages 是计算属性（无 setter），
 * 直接序列化/反序列化做缓存会出问题；用本 DTO 做前后端契约 + 缓存都稳。
 */
@Data
public class PageResult<T> {

    private List<T> records;
    private long total;
    private long size;
    private long current;
    private long pages;

    public static <T> PageResult<T> of(IPage<?> page, List<T> records) {
        PageResult<T> r = new PageResult<>();
        r.setRecords(records);
        r.setTotal(page.getTotal());
        r.setSize(page.getSize());
        r.setCurrent(page.getCurrent());
        r.setPages(page.getPages());
        return r;
    }
}
