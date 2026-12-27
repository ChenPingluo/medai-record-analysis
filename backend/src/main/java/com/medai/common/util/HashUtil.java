package com.medai.common.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 哈希摘要工具类（SHA-256）。
 *
 * <p>主要用于病历版本原文 contentHash 计算，实现相同内容不重复生成版本。</p>
 */
public final class HashUtil {

    private HashUtil() {
    }

    /**
     * 计算字符串的 SHA-256 摘要（UTF-8 编码，64 位小写十六进制字符串）。
     *
     * @param raw 原始文本（null 按空串处理）
     * @return 64 位小写十六进制哈希字符串
     */
    public static String sha256(String raw) {
        String input = raw == null ? "" : raw;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            // JDK 17 标准环境必然包含 SHA-256，此处仅作防御性包装
            throw new IllegalStateException("当前 JDK 环境不支持 SHA-256 算法", e);
        }
    }
}
