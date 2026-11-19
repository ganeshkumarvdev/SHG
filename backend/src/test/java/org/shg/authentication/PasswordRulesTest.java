package org.shg.authentication;

import org.junit.jupiter.api.Test;
import org.shg.shared.security.PasswordRules;
import static org.junit.jupiter.api.Assertions.*;

class PasswordRulesTest {
    @Test void normalizesIdentifiersWithoutLocaleDependentCasing() {
        assertEquals("admin.i@example.org", PasswordRules.normalizeLogin("Admin.I@Example.org"));
        assertThrows(IllegalArgumentException.class, () -> PasswordRules.normalizeLogin(" admin "));
    }
    @Test void rejectsShortAndOversizedPasswordsInsteadOfTruncating() {
        assertThrows(IllegalArgumentException.class, () -> PasswordRules.validateNewPassword("short"));
        assertThrows(IllegalArgumentException.class, () -> PasswordRules.validateNewPassword("a".repeat(73)));
        assertDoesNotThrow(() -> PasswordRules.validateNewPassword("a".repeat(72)));
    }
    @Test void enforcesUtf8BytesForUnicodePasswords() {
        assertDoesNotThrow(() -> PasswordRules.validateNewPassword("அ".repeat(24)));
        assertThrows(IllegalArgumentException.class, () -> PasswordRules.validateNewPassword("அ".repeat(25)));
    }
}
