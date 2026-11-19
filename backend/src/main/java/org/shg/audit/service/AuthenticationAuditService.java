package org.shg.audit.service;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticationAuditService {
    private final AuditWriter audit;
    public AuthenticationAuditService(AuditWriter audit) { this.audit = audit; }
    @Transactional
    public void logout(UUID userId) { audit.append(userId, "LOGOUT", "USER", userId, "Account owner logged out"); }
}
