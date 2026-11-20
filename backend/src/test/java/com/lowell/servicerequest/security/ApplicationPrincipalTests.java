package com.lowell.servicerequest.security;

import com.lowell.servicerequest.entity.ApplicationUser;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_REQUESTER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApplicationPrincipalTests {

    @Test
    void snapshotsAuthoritiesAndKeepsIdentityStableWhenCredentialsAreErased() {
        AtomicReference<String> authority = new AtomicReference<>(ROLE_REQUESTER);
        List<GrantedAuthority> supplied = new ArrayList<>(List.of(authority::get));
        ApplicationPrincipal principal = new ApplicationPrincipal(23L, "test_requester", "synthetic-hash", supplied);
        ApplicationPrincipal sameIdentity = new ApplicationPrincipal(23L, "test_requester", "another-hash", supplied);
        int identityHash = principal.hashCode();

        authority.set("ROLE_OTHER");
        supplied.clear();
        assertThat(principal.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly(ROLE_REQUESTER);
        assertThatThrownBy(() -> principal.getAuthorities().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThat(principal.toString()).doesNotContain("synthetic-hash");

        principal.eraseCredentials();

        assertThat(principal.getPassword()).isNull();
        assertThat(principal).isEqualTo(sameIdentity).hasSameHashCodeAs(sameIdentity);
        assertThat(principal.hashCode()).isEqualTo(identityHash);
    }

    @Test
    void serializesTheAuthenticatedContextWithoutCredentialsOrJpaEntity() throws Exception {
        ApplicationPrincipal principal = new ApplicationPrincipal(23L, "test_requester", "synthetic-hash",
                List.of(new SimpleGrantedAuthority(ROLE_REQUESTER)));
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, "synthetic-password", principal.getAuthorities());
        authentication.eraseCredentials();

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(new SecurityContextImpl(authentication));
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            SecurityContextImpl restored = (SecurityContextImpl) in.readObject();
            assertThat(restored.getAuthentication().getCredentials()).isNull();
            ApplicationPrincipal restoredPrincipal = (ApplicationPrincipal) restored.getAuthentication().getPrincipal();
            assertThat(restoredPrincipal).isEqualTo(principal);
            assertThat(restoredPrincipal.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                    .containsExactly(ROLE_REQUESTER);
            assertThat(restoredPrincipal.getPassword()).isNull();
        }
        assertThat(ApplicationPrincipal.class.getDeclaredFields()).extracting(Field::getType)
                .doesNotContain(ApplicationUser.class);
    }
}
