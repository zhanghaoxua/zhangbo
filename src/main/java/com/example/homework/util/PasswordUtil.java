package com.example.homework.util;

import java.security.MessageDigest;

/** 密码工具类：MD5(固定盐 + 明文)，避免明文入库 */
public final class PasswordUtil {
    private static final String SALT = "homework2026";

    private PasswordUtil() { }

    public static String encrypt(String raw) {
        if (raw == null) {
            return "";
        }
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] bytes = md.digest((SALT + raw).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                String hex = Integer.toHexString(b & 0xff);
                if (hex.length() == 1) {
                    sb.append('0');
                }
                sb.append(hex);
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("密码加密失败", e);
        }
    }

    public static boolean matches(String raw, String stored) {
        return encrypt(raw).equalsIgnoreCase(stored);
    }
}
