package org.shg.users.service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authentication.service.PasswordResetRateLimiter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.shared.error.ApiException;
import org.shg.shared.security.PasswordRules;
import org.shg.shared.security.SessionIdentity;
import org.shg.users.api.PasswordRecoveryController.*;
import org.shg.users.domain.UserAccount;
import org.shg.users.repository.PasswordResetRepository;
import org.shg.users.repository.UserAccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class PasswordRecoveryService {
    private final UserAccountRepository users;private final PasswordResetRepository grants;private final AdministrationGuard guard;
    private final PasswordEncoder passwords;private final AuditWriter audit;private final Clock clock;private final int ttlMinutes;
    private final SecureRandom random=new SecureRandom();
    public PasswordRecoveryService(UserAccountRepository users,PasswordResetRepository grants,AdministrationGuard guard,PasswordEncoder passwords,AuditWriter audit,Clock clock,
            @Value("${shg.security.reset-ttl-minutes:15}") int ttlMinutes) {
        if(ttlMinutes<1 || ttlMinutes>60) { throw new IllegalArgumentException("Recovery lifetime must be 1 to 60 minutes"); }
        this.users=users;this.grants=grants;this.guard=guard;this.passwords=passwords;this.audit=audit;this.clock=clock;this.ttlMinutes=ttlMinutes;
    }
    private SessionIdentity manager(UUID target,Issue body) {
        var actor=guard.require("USER_MANAGE",true);guard.require("PASSWORD_RESET_ISSUE",false);
        if(actor.userId().equals(target)) { throw ApiException.denied(); }guard.requireUserDelegationCeiling(actor.userId(),target);
        var current=users.findById(actor.userId()).orElseThrow(ApiException::denied);
        if(body.currentPassword().getBytes(StandardCharsets.UTF_8).length>72 || !passwords.matches(body.currentPassword(),current.getPasswordHash())) {
            throw new ApiException(401,"AUTHENTICATION_FAILED","Authentication failed."); }
        return actor;
    }
    public Issued issue(UUID target,Issue body) {
        var actor=manager(target,body);var user=users.findById(target).orElseThrow(ApiException::missing);
        if(!user.isActive()) { throw new ApiException(409,"ACCOUNT_INACTIVE","Activate the account through the normal administration workflow before recovery."); }
        if(user.getVersion()!=body.expectedVersion()) { throw ApiException.conflict(); }
        byte[] bytes=new byte[32];random.nextBytes(bytes);String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var now=clock.instant();var expires=now.plusSeconds(ttlMinutes*60L);UUID id=UUID.randomUUID();
        grants.supersede(target,actor.userId(),now);grants.insert(id,target,PasswordResetRateLimiter.hash(token),user.getVersion(),user.getAuthorizationVersion(),actor.userId(),actor.authorizationVersion(),now,expires,body.reason());
        audit.appendChange(actor.userId(),"PASSWORD_RESET_ISSUED","USER",target,body.reason(),Map.of("grantId",id,"expiresAt",expires.toString()));
        return new Issued(id,token,expires);
    }
    public void revoke(UUID target,UUID grant,Issue body) {
        var actor=manager(target,body);var user=users.findById(target).orElseThrow(ApiException::missing);
        if(user.getVersion()!=body.expectedVersion()) { throw ApiException.conflict(); }
        if(!grants.revoke(target,grant,actor.userId(),clock.instant())) { throw ApiException.conflict(); }
        audit.appendChange(actor.userId(),"PASSWORD_RESET_REVOKED","USER",target,body.reason(),Map.of("grantId",grant));
    }
    private static ApiException invalid() { return new ApiException(400,"INVALID_PASSWORD_RESET","This recovery token is invalid or unavailable. Request a new grant from account support."); }
    public void redeem(Redeem body) {
        if(!body.token().matches("[A-Za-z0-9_-]{43}")) { throw invalid(); }
        String hash=PasswordResetRateLimiter.hash(body.token());var grant=grants.byHash(hash);
        if(grant==null || grant.ended() || !clock.instant().isBefore(grant.expiresAt())) { throw invalid(); }
        // Unknown secrets never acquire the global privileged-write lock.
        guard.lock();grant=grants.byHash(hash);
        if(grant==null || grant.ended() || !clock.instant().isBefore(grant.expiresAt())) { throw invalid(); }
        UserAccount user=users.findById(grant.user()).orElseThrow(PasswordRecoveryService::invalid);
        var issuer=users.findById(grant.issuer()).orElseThrow(PasswordRecoveryService::invalid);
        if(!user.isActive() || user.getVersion()!=grant.userVersion() || user.getAuthorizationVersion()!=grant.userAuthorizationVersion()
                || !issuer.isActive() || issuer.isMustChangePassword() || issuer.getAuthorizationVersion()!=grant.issuerAuthorizationVersion()
                || !guard.organizationPermissions(issuer.getId()).containsAll(Set.of("USER_MANAGE","PASSWORD_RESET_ISSUE"))) { throw invalid(); }
        try { guard.requireUserDelegationCeiling(issuer.getId(),user.getId()); }catch(ApiException denied) { throw invalid(); }
        PasswordRules.validateNewPassword(body.newPassword());if(passwords.matches(body.newPassword(),user.getPasswordHash())) { throw new ApiException(400,"PASSWORD_REUSE","Choose a different password."); }
        String encoded=passwords.encode(body.newPassword());var completedAt=clock.instant();if(!completedAt.isBefore(grant.expiresAt())) { throw invalid(); }
        user.changePassword(encoded);users.save(user);users.flush();
        grants.redeemed(grant.id(),user.getId(),completedAt);
        audit.appendChange(user.getId(),"PASSWORD_RESET_COMPLETED","USER",user.getId(),"Account owner completed assisted recovery",Map.of("grantId",grant.id(),"issuerId",issuer.getId()));
    }
}
