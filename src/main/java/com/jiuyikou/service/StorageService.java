package com.jiuyikou.service;

/**
 * 对象存储抽象。
 * 现在只有阿里云 OSS 一个实现；将来换 MinIO 只需新增实现类，调用方不动。
 *
 * 约定：对外只暴露本服务的相对路径（/api/v1/file/...），不直接给 OSS 地址。
 * 原因：bucket 所在账号开了「阻止公共访问」，直连会 403；走一层后端代理，
 * 既能出图，又把「谁能读」收回到应用里，将来要加鉴权只改一处。
 */
public interface StorageService {

    /** 配置齐全且可用 */
    boolean enabled();

    /**
     * 上传一张餐食图。
     *
     * @return 可直接给前端渲染的相对路径；未启用或上传失败返回 null（不影响识别主流程）
     */
    String uploadMeal(Long userId, byte[] jpeg);

    /** 判断路径是不是本存储签发的，写入记录前用它挡掉外部地址 */
    boolean isOwnPath(String path);

    /** 按 key 读回图片字节；不存在返回 null */
    byte[] download(String key);
}