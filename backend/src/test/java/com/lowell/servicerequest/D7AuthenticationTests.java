package com.lowell.servicerequest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowell.servicerequest.dto.CreateTicketRequest;
import com.lowell.servicerequest.dto.TicketResponse;
import com.lowell.servicerequest.entity.ApplicationUser;
import com.lowell.servicerequest.repository.UserRepository;
import com.lowell.servicerequest.security.ApplicationPrincipal;
import com.lowell.servicerequest.security.CurrentActorProvider;
import com.lowell.servicerequest.service.D6DatabaseGuard;
import com.lowell.servicerequest.service.TicketService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties =
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration")
@AutoConfigureMockMvc
@ActiveProfiles({"mysql", "d6-local"})
class D7AuthenticationTests {

    @MockitoBean(name = "dataSource")
    private com.zaxxer.hikari.HikariDataSource dataSource;

    private static final String TICKET_API = "/api/tickets";
    private static final String TICKET_DETAIL = TICKET_API + "/1005";
    private static final String DEMO_USER = "requester_a";
    private static final String TEST_PASSWORD = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CurrentActorProvider currentActorProvider;

    @MockitoBean
    private UserRepository users;

    @MockitoBean
    private D6DatabaseGuard databaseGuard;

    @MockitoBean
    private TicketService tickets;

    @MockitoBean
    private org.springframework.transaction.PlatformTransactionManager transactions;

    @org.junit.jupiter.api.BeforeEach
    void useSyntheticTransactions() {
        when(transactions.getTransaction(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> new org.springframework.transaction.support.SimpleTransactionStatus());
    }

    @Test
    void anonymousBrowserRedirectsButAnonymousApiGets401() throws Exception {
        mvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("http://localhost/login"));
        mvc.perform(get(TICKET_DETAIL).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"));
        mvc.perform(get(TICKET_API)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/session")).andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"));
        mvc.perform(createTicket().with(csrf()))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(users, tickets);
    }

    @ParameterizedTest
    @CsvSource({"1, requester_a, Requester, REQUESTER", "3, admin, Administrator, ADMINISTRATOR"})
    void returnsOnlyCurrentIdentityAndCsrf(long id, String username, String databaseRole, String role) throws Exception {
        account(id, username, databaseRole);

        mvc.perform(get("/api/session").session(signIn(username)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.actorId").value((int) id))
                .andExpect(jsonPath("$.role").value(role))
                .andExpect(jsonPath("$.csrf.parameterName").value("_csrf"))
                .andExpect(jsonPath("$.csrf.headerName").value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.csrf.token").isNotEmpty())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void authenticatesFromRepositoryAndReusesSession() throws Exception {
        account(1L, DEMO_USER, "Requester");
        MvcResult form = loginPage();
        MockHttpSession before = session(form);
        String previousId = before.getId();
        MockHttpSession signedIn = session(mvc.perform(login(form, DEMO_USER, TEST_PASSWORD))
                .andExpect(redirectedUrl("/"))
                .andExpect(authenticated().withUsername(DEMO_USER))
                .andReturn());

        assertThat(signedIn.getId()).isNotEqualTo(previousId);
        verify(databaseGuard).requireIsolatedDatabase();
        verify(users).findByUsername(DEMO_USER);
        mvc.perform(get("/").session(signedIn))
                .andExpect(status().isOk())
                .andExpect(authenticated().withUsername(DEMO_USER));

        when(tickets.findDetail(1005L)).thenReturn(Optional.of(ticket()));
        mvc.perform(get(TICKET_DETAIL).session(signedIn))
                .andExpect(status().isOk())
                .andExpect(authenticated().withUsername(DEMO_USER));
    }

    @ParameterizedTest
    @CsvSource({
            "1, requester_a, Requester, ROLE_REQUESTER",
            "2, requester_b, Requester, ROLE_REQUESTER",
            "3, admin, Administrator, ROLE_ADMINISTRATOR"
    })
    void storesTheDatabaseIdentityAndErasesCredentialsAfterFormLogin(
            long id, String username, String databaseRole, String authority) throws Exception {
        account(id, username, databaseRole);
        MockHttpSession signedIn = signIn(username);
        SecurityContext context = (SecurityContext) signedIn.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(context).isNotNull();
        Authentication authentication = context.getAuthentication();
        assertThat(authentication.getPrincipal()).isExactlyInstanceOf(ApplicationPrincipal.class);
        ApplicationPrincipal principal = (ApplicationPrincipal) authentication.getPrincipal();

        assertThat(principal.getUserId()).isEqualTo(id);
        assertThat(principal.getUsername()).isEqualTo(username);
        assertThat(principal.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly(authority);
        assertThat(authentication.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly(authority);
        assertThat(principal.getPassword()).isNull();
        assertThat(authentication.getCredentials()).isNull();
        verify(users).findByUsername(username);

        SecurityContext previousContext = SecurityContextHolder.getContext();
        SecurityContextHolder.setContext(context);
        try {
            CurrentActorProvider.Role expectedRole = databaseRole.equals("Requester")
                    ? CurrentActorProvider.Role.REQUESTER : CurrentActorProvider.Role.ADMINISTRATOR;
            assertThat(currentActorProvider.requireCurrentActor())
                    .isEqualTo(new CurrentActorProvider.Actor(id, username, expectedRole));
        } finally {
            SecurityContextHolder.setContext(previousContext);
        }
    }

    @Test
    void unknownDatabaseRoleCannotAuthenticate() throws Exception {
        account(1L, DEMO_USER, "Unrecognized");

        mvc.perform(login(loginPage(), DEMO_USER, TEST_PASSWORD))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
        verifyNoInteractions(tickets);
    }

    @Test
    void wrongPasswordFailsWithoutAnAuthenticatedSession() throws Exception {
        account(1L, DEMO_USER, "Requester");
        MockHttpSession failed = session(mvc.perform(login(loginPage(), DEMO_USER, UUID.randomUUID().toString()))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated())
                .andReturn());
        mvc.perform(get(TICKET_DETAIL).session(failed)).andExpect(status().isUnauthorized());
        verifyNoInteractions(tickets);
    }

    @Test
    void existingSeedPlaceholderCannotAuthenticate() throws Exception {
        account(1L, DEMO_USER, "Requester", "NOT_CONFIGURED_D4_ONLY");
        mvc.perform(login(loginPage(), DEMO_USER, TEST_PASSWORD))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
        verifyNoInteractions(tickets);
    }

    @Test
    void loginWithoutValidCsrfDoesNotLookUpCredentials() throws Exception {
        MockHttpServletRequestBuilder missing = post("/login")
                .param("username", DEMO_USER).param("password", TEST_PASSWORD);
        mvc.perform(missing).andExpect(status().isForbidden());
        mvc.perform(post("/login").with(csrf().useInvalidToken())
                        .param("username", DEMO_USER).param("password", TEST_PASSWORD))
                .andExpect(status().isForbidden());
        verifyNoInteractions(users, databaseGuard);
    }

    @Test
    void logoutRequiresCsrfAndInvalidatesTheSession() throws Exception {
        account(1L, DEMO_USER, "Requester");
        MockHttpSession signedIn = signIn(DEMO_USER);
        MvcResult form = mvc.perform(get("/logout").session(signedIn))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andReturn();
        CsrfToken token = token(form);
        mvc.perform(post("/logout").session(signedIn)).andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(signedIn).param(token.getParameterName(), "invalid"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/").session(signedIn)).andExpect(authenticated().withUsername(DEMO_USER));

        String oldSessionId = signedIn.getId();
        mvc.perform(post("/logout").session(signedIn).param(token.getParameterName(), token.getToken()))
                .andExpect(redirectedUrl("/login?logout"))
                .andExpect(unauthenticated());
        assertThat(signedIn.isInvalid()).isTrue();
        mvc.perform(get(TICKET_DETAIL).cookie(new Cookie("JSESSIONID", oldSessionId)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ticketPostRequiresValidCsrfEvenWithAnAuthenticatedSession() throws Exception {
        account(1L, DEMO_USER, "Requester");
        MvcResult loginPage = loginPage();
        CsrfToken preLoginToken = token(loginPage);
        String oldHeader = preLoginToken.getHeaderName();
        String oldValue = preLoginToken.getToken();
        MockHttpSession signedIn = session(mvc.perform(login(loginPage, DEMO_USER, TEST_PASSWORD))
                .andExpect(authenticated().withUsername(DEMO_USER)).andReturn());
        var sessionResponse = mvc.perform(get("/api/session").session(signedIn))
                .andExpect(status().isOk()).andReturn().getResponse();
        var csrf = mapper.readTree(sessionResponse.getContentAsByteArray()).get("csrf");

        mvc.perform(createTicket().session(signedIn)).andExpect(status().isForbidden());
        mvc.perform(createTicket().session(signedIn).header(oldHeader, oldValue))
                .andExpect(status().isForbidden());
        verifyNoInteractions(tickets);

        CreateTicketRequest request = new CreateTicketRequest("Printer", "Offline", 1L);
        when(tickets.create(request)).thenReturn(ticket());
        mvc.perform(createTicket().session(signedIn).header(csrf.get("headerName").asText(), csrf.get("token").asText()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", TICKET_DETAIL));
        verify(tickets).create(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"requester_b", "admin"})
    void loginSessionUsesDatabaseRoleForTicketRequests(String username) throws Exception {
        boolean admin = username.equals("admin");
        account(admin ? 3L : 2L, username, admin ? "Administrator" : "Requester");
        MockHttpSession signedIn = signIn(username);
        mvc.perform(get("/").session(signedIn))
                .andExpect(status().isOk())
                .andExpect(authenticated().withRoles(admin ? "ADMINISTRATOR" : "REQUESTER"));
        long id = admin ? 1005L : 1001L;
        when(tickets.findDetail(id)).thenReturn(Optional.of(
                new TicketResponse(id, "Printer", "Offline", 1L, admin ? 1L : 2L, "New", Instant.EPOCH)));
        mvc.perform(get(TICKET_API + "/{id}", id).session(signedIn).header("X-User-Id", "1"))
                .andExpect(status().isOk());
        CreateTicketRequest request = new CreateTicketRequest("Printer", "Offline", 1L);
        if (admin) {
            mvc.perform(createTicket().session(signedIn).with(csrf()).header("X-User-Id", "1"))
                    .andExpect(status().isForbidden());
            verify(tickets, never()).create(request);
        } else {
            when(tickets.create(request)).thenReturn(new TicketResponse(
                    1006L, "Printer", "Offline", 1L, 2L, "New", Instant.EPOCH));
            mvc.perform(createTicket().session(signedIn).with(csrf()).header("X-User-Id", "1"))
                    .andExpect(status().isCreated());
            verify(tickets).create(request);
        }
    }

    @Test
    void matchingUsernameUsesTheStoredIdWithoutRequiringASeedId() throws Exception {
        account(42L, DEMO_USER, "Requester");
        MockHttpSession signedIn = signIn(DEMO_USER);
        SecurityContext context = (SecurityContext) signedIn.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        ApplicationPrincipal principal = (ApplicationPrincipal) context.getAuthentication().getPrincipal();
        assertThat(principal.getUserId()).isEqualTo(42L);
        when(tickets.findDetail(1005L)).thenReturn(Optional.empty());
        mvc.perform(get(TICKET_DETAIL).session(signedIn)).andExpect(status().isNotFound());
        verify(tickets).findDetail(1005L);
    }

    private void account(long id, String username, String role) {
        account(id, username, role, passwordEncoder.encode(TEST_PASSWORD));
    }

    private void account(long id, String username, String role, String passwordHash) {
        ApplicationUser user = mock(ApplicationUser.class);
        when(user.getId()).thenReturn(id);
        when(user.getUsername()).thenReturn(username);
        when(user.getPasswordHash()).thenReturn(passwordHash);
        when(user.getRole()).thenReturn(role);
        when(users.findByUsername(username)).thenReturn(Optional.of(user));
    }

    private MvcResult loginPage() throws Exception {
        return mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andReturn();
    }

    private MockHttpSession signIn(String username) throws Exception {
        return session(mvc.perform(login(loginPage(), username, TEST_PASSWORD))
                .andExpect(authenticated().withUsername(username))
                .andReturn());
    }

    private static MockHttpServletRequestBuilder login(MvcResult form, String username, String password) {
        CsrfToken token = token(form);
        return post("/login").session(session(form)).param("username", username).param("password", password)
                .param(token.getParameterName(), token.getToken());
    }

    private static CsrfToken token(MvcResult result) {
        return (CsrfToken) result.getRequest().getAttribute(CsrfToken.class.getName());
    }

    private static MockHttpSession session(MvcResult result) {
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private static MockHttpServletRequestBuilder createTicket() {
        return post(TICKET_API).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"title":"Printer","description":"Offline","categoryId":1}
                        """);
    }

    private static TicketResponse ticket() {
        return new TicketResponse(1005L, "Printer", "Offline", 1L, 1L, "New", Instant.EPOCH);
    }
}
