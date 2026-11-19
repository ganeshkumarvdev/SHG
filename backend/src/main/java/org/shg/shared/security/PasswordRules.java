package org.shg.shared.security;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class PasswordRules {
    private PasswordRules() { }

    public static String normalizeLogin(String login) {
        if (login == null || !login.matches("[A-Za-z0-9][A-Za-z0-9._@+\\-]{2,149}")) {
            throw new IllegalArgumentException("Invalid login identifier");
        }
        return login.toLowerCase(Locale.ROOT);
    }

    public static void validateNewPassword(String password) {
        if (password == null || password.isBlank() || password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password must contain at least 12 characters and no more than 72 UTF-8 bytes");
        }
    }
}
