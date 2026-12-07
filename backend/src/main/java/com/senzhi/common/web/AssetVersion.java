package com.senzhi.common.web;

/**
 * 静态资源版本号：应用启动时生成一次，JSP 里拼到 js/css 的 ?v= 上。
 * 目的：改完前端文件重新部署后，浏览器不会继续用旧的缓存副本。
 */
public final class AssetVersion {

    /** 启动时间戳（36 进制，短一点） */
    public static final String STAMP = Long.toString(System.currentTimeMillis() / 1000L, 36);

    private AssetVersion() {
    }
}