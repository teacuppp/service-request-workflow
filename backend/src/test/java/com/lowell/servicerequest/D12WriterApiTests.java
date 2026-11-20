package com.lowell.servicerequest;

import com.lowell.servicerequest.entity.Category;
import com.lowell.servicerequest.entity.StatusHistory;
import com.lowell.servicerequest.entity.Ticket;
import com.lowell.servicerequest.repository.CategoryRepository;
import com.lowell.servicerequest.repository.StatusHistoryRepository;
import com.lowell.servicerequest.repository.TicketRepository;
import com.lowell.servicerequest.repository.UserRepository;
import com.lowell.servicerequest.security.ApplicationPrincipal;
import com.lowell.servicerequest.service.D12WriterDatabaseGuard;
import com.lowell.servicerequest.service.TicketService;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
        + "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration")
@AutoConfigureMockMvc
@ActiveProfiles("d12-4-writer")
class D12WriterApiTests {
    private static final String CREATE = """
            {"title":"Desk lamp","description":"Lamp does not work","categoryId":2}
            """;
    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Transactions {}

    @Autowired MockMvc mvc;
    @Autowired TicketService service;
    @MockitoBean(name = "d12WriterDataSource") HikariDataSource dataSource;
    @MockitoBean D12WriterDatabaseGuard guard;
    @MockitoBean UserRepository users;
    @MockitoBean CategoryRepository categories;
    @MockitoBean TicketRepository tickets;
    @MockitoBean StatusHistoryRepository history;
    @MockitoBean PlatformTransactionManager transactions;

    @BeforeEach void mockTransaction() {
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
    }

    @Test void requesterCreatesTicketUsingSessionOwnerAndNewStatus() throws Exception {
        when(categories.existsById(2L)).thenReturn(true);
        when(tickets.save(any(Ticket.class))).thenAnswer(call -> {
            Ticket ticket = call.getArgument(0);
            assertThat(ticket.getCreatedBy()).isEqualTo(12001L);
            assertThat(ticket.getStatus()).isEqualTo("New");
            ReflectionTestUtils.setField(ticket, "id", 5L);
            return ticket;
        });
        mvc.perform(post("/api/tickets").with(requester()).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isCreated()).andExpect(header().string("Location", "/api/tickets/5"))
                .andExpect(jsonPath("$.createdBy").value(12001)).andExpect(jsonPath("$.status").value("New"));
        verifyNoInteractions(dataSource);
    }

    @Test void createRejectsRolesForgeryAndMissingCsrfOrCategory() throws Exception {
        mvc.perform(post("/api/tickets").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/tickets").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/tickets").with(requester()).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/tickets").with(requester()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE.replace("\"categoryId\":2", "\"categoryId\":2,\"createdBy\":9")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/tickets").with(requester()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.categoryId").exists());
        verifyNoInteractions(tickets, dataSource);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "title|{\"title\":\"   \",\"description\":\"Lamp does not work\",\"categoryId\":2}",
            "description|{\"title\":\"Desk lamp\",\"description\":\"   \",\"categoryId\":2}",
            "categoryId|{\"title\":\"Desk lamp\",\"description\":\"Lamp does not work\",\"categoryId\":0}"
    }, delimiter = '|')
    void createRejectsInvalidFieldsWithoutSaving(String field, String json) throws Exception {
        mvc.perform(post("/api/tickets").with(requester()).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors." + field).isString());
        verifyNoInteractions(tickets, dataSource);
    }

    @ParameterizedTest @CsvSource({"New,In Progress", "In Progress,Resolved"})
    void validTransitionsFlushStateThenHistoryThroughProxy(String from, String to) throws Exception {
        when(tickets.findByIdForUpdate(5L)).thenReturn(Optional.of(ticket(from)));
        mvc.perform(patch("/api/tickets/5/status").with(admin()).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + to + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(to));
        assertThat(AopUtils.isAopProxy(service)).isTrue();
        var order=inOrder(transactions, guard, tickets, history);
        order.verify(transactions).getTransaction(any());
        order.verify(guard).requireIsolatedDatabase();
        order.verify(tickets).findByIdForUpdate(5L);
        order.verify(tickets).flush();
        order.verify(history).save(argThat(entry -> entry.getChangedBy().equals(12003L)
                && entry.getFromStatus().equals(from) && entry.getToStatus().equals(to)));
        order.verify(history).flush();
        order.verify(transactions).commit(any());
    }

    @ParameterizedTest @CsvSource({"New,Resolved", "Resolved,In Progress", "In Progress,In Progress"})
    void invalidTransitionsAreConflicts(String from, String to) throws Exception {
        when(tickets.findByIdForUpdate(5L)).thenReturn(Optional.of(ticket(from)));
        mvc.perform(patch("/api/tickets/5/status").with(admin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + to + "\"}"))
                .andExpect(status().isConflict());
        verifyNoInteractions(history);
    }

    @Test void historyFailureRollsBackMockTransactionAndIsNotSuccess() throws Exception {
        when(tickets.findByIdForUpdate(5L)).thenReturn(Optional.of(ticket("New")));
        doThrow(new DataIntegrityViolationException("synthetic")).when(history).save(any(StatusHistory.class));
        mvc.perform(patch("/api/tickets/5/status").with(admin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"In Progress\"}"))
                .andExpect(status().isInternalServerError());
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @Test void requesterCannotUpdateOrReadAnotherOwnersTicket() throws Exception {
        mvc.perform(patch("/api/tickets/5/status").with(requester()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"In Progress\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/tickets/5").with(requester())).andExpect(status().isNotFound());
        mvc.perform(get("/api/tickets/5/history").with(requester())).andExpect(status().isNotFound());
        verify(tickets, never()).findByIdForUpdate(any());
        verifyNoInteractions(history);
    }

    @Test void categoryDirectoryIsAuthenticatedAndOnlyReturnsIdAndName() throws Exception {
        Category category = mock(Category.class);
        when(category.getId()).thenReturn(2L);
        when(category.getName()).thenReturn("Facilities");
        when(categories.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(category));
        mvc.perform(get("/api/categories")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/categories").with(requester())).andExpect(status().isOk())
                .andExpect(content().json("[{\"id\":2,\"name\":\"Facilities\"}]", true));
        mvc.perform(get("/api/categories").with(admin())).andExpect(status().isOk());
        mvc.perform(get("/api/session").with(requester())).andExpect(jsonPath("$.writerProfile").value(true));
        verify(guard, times(2)).requireIsolatedDatabase();
        verifyNoInteractions(dataSource);
    }

    private Ticket ticket(String status) {
        Ticket ticket=Ticket.open("Lamp", "No light", 2L, 12001L, LocalDateTime.of(2026, 1, 2, 8, 0));
        ReflectionTestUtils.setField(ticket, "id", 5L);
        ReflectionTestUtils.setField(ticket, "status", status);
        return ticket;
    }

    private RequestPostProcessor requester() {
        return user(new ApplicationPrincipal(12001L, "requester", "unused", AuthorityUtils.createAuthorityList("ROLE_REQUESTER")));
    }

    private RequestPostProcessor admin() {
        return user(new ApplicationPrincipal(12003L, "admin", "unused", AuthorityUtils.createAuthorityList("ROLE_ADMINISTRATOR")));
    }
}
