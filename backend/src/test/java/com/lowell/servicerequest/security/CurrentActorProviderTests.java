package com.lowell.servicerequest.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_ADMINISTRATOR;
import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_REQUESTER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CurrentActorProviderTests {

    private final CurrentActorProvider provider = new CurrentActorProvider();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @CsvSource({
            "1, requester_a, ROLE_REQUESTER, REQUESTER",
            "2, requester_b, ROLE_REQUESTER, REQUESTER",
            "3, admin, ROLE_ADMINISTRATOR, ADMINISTRATOR"
    })
    void readsOnlyTheIdentityFromTheAuthenticatedPrincipal(
            long id, String username, String authorities, CurrentActorProvider.Role expectedRole) {
        authenticate(new ApplicationPrincipal(id, username, null,
                AuthorityUtils.commaSeparatedStringToAuthorityList(authorities)));

        assertThat(provider.requireCurrentActor()).isEqualTo(new CurrentActorProvider.Actor(id, username, expectedRole));
    }

    @Test
    void rejectsMissingAuthentication() {
        assertAuthenticationRequired();
    }

    @Test
    void rejectsAnonymousAuthentication() {
        setAuthentication(new AnonymousAuthenticationToken(
                "test-anonymous", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertAuthenticationRequired();
    }

    @Test
    void rejectsAnUnexpectedPrincipalTypeEvenWhenAuthenticated() {
        setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "requester_a", null, AuthorityUtils.createAuthorityList(ROLE_REQUESTER)));

        assertAuthenticationRequired();
    }

    @Test
    void rejectsAnUnauthenticatedApplicationPrincipal() {
        ApplicationPrincipal principal = principal(23L, ROLE_REQUESTER);
        setAuthentication(UsernamePasswordAuthenticationToken.unauthenticated(principal, null));

        assertAuthenticationRequired();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0L, -1L})
    void rejectsInvalidDatabaseIds(Long id) {
        authenticate(principal(id, ROLE_REQUESTER));

        assertThatThrownBy(provider::requireCurrentActor).isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_UNKNOWN", "UNKNOWN_PERMISSION", "ROLE_REQUESTER,UNKNOWN_PERMISSION",
            "ROLE_REQUESTER,ROLE_UNKNOWN", ROLE_REQUESTER + "," + ROLE_ADMINISTRATOR})
    void rejectsUnknownMissingOrAmbiguousRoles(String authorities) {
        authenticate(new ApplicationPrincipal(23L, "test_user", null,
                AuthorityUtils.commaSeparatedStringToAuthorityList(authorities)));

        assertThatThrownBy(provider::requireCurrentActor).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsMissingRoles() {
        authenticate(new ApplicationPrincipal(23L, "test_user", null, List.of()));

        assertThatThrownBy(provider::requireCurrentActor).isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {ROLE_ADMINISTRATOR, "ROLE_REQUESTER,UNKNOWN_PERMISSION"})
    void rejectsAuthenticationAuthoritiesThatDoNotMatchThePrincipal(String authorities) {
        setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal(23L, ROLE_REQUESTER), null,
                AuthorityUtils.commaSeparatedStringToAuthorityList(authorities)));

        assertThatThrownBy(provider::requireCurrentActor).isInstanceOf(AccessDeniedException.class);
    }

    private void assertAuthenticationRequired() {
        assertThatThrownBy(provider::requireCurrentActor)
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }

    private static ApplicationPrincipal principal(Long id, String role) {
        return new ApplicationPrincipal(id, "test_user", null, AuthorityUtils.createAuthorityList(role));
    }

    private static void authenticate(ApplicationPrincipal principal) {
        setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
    }

    private static void setAuthentication(Authentication authentication) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }
}
