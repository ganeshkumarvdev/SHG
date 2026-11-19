package org.shg.authentication.service;

import org.shg.audit.service.AuditWriter;
import org.shg.shared.security.SessionIdentity;
import org.shg.authentication.service.DatabaseUserDetailsService.CredentialUser;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionAuthenticationService {
    private final AuthenticationManager authentication;
    private final AuditWriter audit;
    public SessionAuthenticationService(AuthenticationManager authentication, AuditWriter audit) {
        this.authentication = authentication; this.audit = audit;
    }
    @Transactional
    public SessionIdentity authenticate(String login, String password) {
        var result = authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(login, password));
        if (!(result.getPrincipal() instanceof CredentialUser user)) { throw new BadCredentialsException("Authentication failed"); }
        audit.append(user.id(), "LOGIN", "USER", user.id(), "Password authentication succeeded");
        return new SessionIdentity(user.id(), user.username(), user.authorizationVersion());
    }
}
