package com.lowell.servicerequest;

import com.lowell.servicerequest.repository.UserRepository;
import com.lowell.servicerequest.security.ApplicationPrincipal;
import com.lowell.servicerequest.service.D12DemoDatabaseGuard;
import com.lowell.servicerequest.service.TicketService;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration," +
        "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration")
@AutoConfigureMockMvc
@ActiveProfiles("d12-demo")
class D12DemoSecurityTests {
    @Autowired MockMvc mvc;
    @MockitoBean(name = "d12DataSource") HikariDataSource dataSource;
    @MockitoBean UserRepository users;
    @MockitoBean D12DemoDatabaseGuard databaseGuard;
    @MockitoBean TicketService tickets;

    @Test
    void anonymousReadsAndMissingLogoutCsrfAreRejected() throws Exception {
        mvc.perform(get("/api/session")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/tickets")).andExpect(status().isUnauthorized());
        mvc.perform(post("/logout").with(user(requester()))).andExpect(status().isForbidden());
    }

    @Test
    void sessionExposesActorRoleAndCsrf() throws Exception {
        mvc.perform(get("/api/session").with(user(requester())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actorId").value(12001))
                .andExpect(jsonPath("$.role").value("REQUESTER"))
                .andExpect(jsonPath("$.csrf.token").isNotEmpty());
    }

    @Test
    void apiWritesStayBlockedEvenWithRoleAndCsrf() throws Exception {
        var admin = new ApplicationPrincipal(12003L, "admin", "unused",
                List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR")));
        mvc.perform(post("/api/tickets").with(user(requester())).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/tickets/12101/status").with(user(admin)).with(csrf()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(tickets, dataSource);
    }

    private ApplicationPrincipal requester() {
        return new ApplicationPrincipal(12001L, "requester", "unused",
                List.of(new SimpleGrantedAuthority("ROLE_REQUESTER")));
    }
}
