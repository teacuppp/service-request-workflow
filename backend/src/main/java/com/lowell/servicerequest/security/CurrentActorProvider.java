package com.lowell.servicerequest.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_ADMINISTRATOR;
import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_REQUESTER;

@Component
public class CurrentActorProvider {

    public Actor requireCurrentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken
                || !(authentication.getPrincipal() instanceof ApplicationPrincipal principal)) {
            throw new AuthenticationCredentialsNotFoundException("An authenticated application user is required.");
        }

        Long userId = principal.getUserId();
        if (userId == null || userId <= 0) {
            throw new AccessDeniedException("The authenticated user ID is invalid.");
        }

        if (principal.getAuthorities().size() != 1 || authentication.getAuthorities().size() != 1) {
            throw new AccessDeniedException("Exactly one application role is required.");
        }
        GrantedAuthority authority = principal.getAuthorities().iterator().next();
        if (!authority.getAuthority().equals(authentication.getAuthorities().iterator().next().getAuthority())) {
            throw new AccessDeniedException("The authenticated application role is inconsistent.");
        }
        Role role = switch (authority.getAuthority()) {
            case ROLE_REQUESTER -> Role.REQUESTER;
            case ROLE_ADMINISTRATOR -> Role.ADMINISTRATOR;
            default -> throw new AccessDeniedException("The authenticated application role is unknown.");
        };
        return new Actor(userId, principal.getUsername(), role);
    }

    public record Actor(Long userId, String username, Role role) {
    }

    public enum Role {
        REQUESTER,
        ADMINISTRATOR
    }
}
