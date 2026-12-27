package dev.aquilacms.cms.config;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;

/**
 * The only authentication bean the module registers. It wraps a privately built {@link AuthenticationManager} so that
 * the manager itself is never a bean: a host that defines its own login setup would otherwise find ours in its way.
 * (Think of it as a closed-over "check this password" function rather than a shared service.)
 */
public class CmsAuthenticator {

    private final AuthenticationManager manager;

    CmsAuthenticator(AuthenticationManager manager) {
        this.manager = manager;
    }

    /** Returns the authenticated token, or throws an {@link AuthenticationException} (e.g. BadCredentialsException). */
    public Authentication authenticate(String username, String password) {
        return manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password));
    }
}
