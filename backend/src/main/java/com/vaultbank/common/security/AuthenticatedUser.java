package com.vaultbank.common.security;

import com.vaultbank.user.Role;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * The principal of an authenticated request, rebuilt from the JWT claims with no DB lookup.
 * Controllers receive it via {@code @AuthenticationPrincipal AuthenticatedUser me}.
 */
public record AuthenticatedUser(Long id, String email, Role role) {

    public List<GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority(role.authority()));
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
