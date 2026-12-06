package org.shg.authentication;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.shg.users.api.PasswordRecoveryController.*;
import static org.junit.jupiter.api.Assertions.*;

class PasswordRecoveryRedactionTest {
    @Test void credentialBearingDtosDoNotExposeSecretsInStringRepresentations() {
        String secret="Never-Log-This-Secret-2026";
        assertFalse(new Issue(0L,secret,"Recovery reason").toString().contains(secret));
        assertFalse(new Redeem(secret,secret).toString().contains(secret));
        assertFalse(new Issued(UUID.randomUUID(),secret,Instant.EPOCH).toString().contains(secret));
    }
}
