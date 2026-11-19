package org.shg.authentication.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.shg.users.contract.CredentialDirectory;
import org.shg.shared.security.PasswordRules;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final CredentialDirectory users;
    public DatabaseUserDetailsService(CredentialDirectory users) { this.users = users; }

    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        String login;
        try { login = PasswordRules.normalizeLogin(username); }
        catch (IllegalArgumentException error) { throw new UsernameNotFoundException("Authentication failed"); }
        var user = users.find(login).orElseThrow(() -> new UsernameNotFoundException("Authentication failed"));
        return new CredentialUser(user.id(), user.login(), user.hash(), user.active(), user.authorizationVersion());
    }

    public record CredentialUser(UUID id, String username, String password, boolean enabled,
                                 long authorizationVersion) implements UserDetails {
        public Collection<? extends GrantedAuthority> getAuthorities() { return List.of(); }
        public String getPassword() { return password; }
        public String getUsername() { return username; }
        public boolean isEnabled() { return enabled; }
        @Override public String toString() { return "CredentialUser[redacted]"; }
    }
}
