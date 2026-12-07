package com.senzhi.common.util;

import org.mindrot.jbcrypt.BCrypt;

/**
 * 密码与安全问题答案均以 BCrypt 摘要存储，不保存明文。
 */
public final class PasswordUtil {

    private PasswordUtil() {
    }

    public static String hash(String raw) {
        return BCrypt.hashpw(raw, BCrypt.gensalt(10));
    }

    public static boolean matches(String raw, String hash) {
        return raw != null && hash != null && BCrypt.checkpw(raw, hash);
    }
}
