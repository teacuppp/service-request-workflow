package com.lowell.servicerequest.security;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

public final class ApplicationPrincipal implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String ROLE_REQUESTER = "ROLE_REQUESTER";
    public static final String ROLE_ADMINISTRATOR = "ROLE_ADMINISTRATOR";

    private final Long userId;
    private final String username;
    private final List<SimpleGrantedAuthority> authorities;
    private String password;

    public ApplicationPrincipal(Long userId, String username, String password,
                                Collection<? extends GrantedAuthority> authorities) {
        this.userId = userId;
        this.username = Objects.requireNonNull(username);
        this.password = password;
        this.authorities = List.copyOf(authorities.stream()
                .map(GrantedAuthority::getAuthority)
                .distinct()
                .sorted()
                .map(SimpleGrantedAuthority::new)
                .toList());
    }

    public Long getUserId() {
        return userId;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public void eraseCredentials() {
        password = null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ApplicationPrincipal principal
                && Objects.equals(userId, principal.userId)
                && username.equals(principal.username);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, username);
    }

    @Override
    public String toString() {
        return "ApplicationPrincipal[userId=" + userId + ", username=" + username + "]";
    }
}
