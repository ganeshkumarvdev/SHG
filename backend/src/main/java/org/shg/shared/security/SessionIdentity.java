package org.shg.shared.security;

import java.io.Serializable;
import java.util.UUID;

/** Session identity contains no password, hash, permission cache or role-name bypass. */
public record SessionIdentity(UUID userId, String login, long authorizationVersion) implements Serializable { }
