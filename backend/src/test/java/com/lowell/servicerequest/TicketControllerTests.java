package com.lowell.servicerequest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lowell.servicerequest.entity.StatusHistory;
import com.lowell.servicerequest.entity.Ticket;
import com.lowell.servicerequest.repository.CategoryRepository;
import com.lowell.servicerequest.repository.StatusHistoryRepository;
import com.lowell.servicerequest.repository.TicketRepository;
import com.lowell.servicerequest.repository.UserRepository;
import com.lowell.servicerequest.security.ApplicationPrincipal;
import com.lowell.servicerequest.service.D6DatabaseGuard;
import com.lowell.servicerequest.service.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.http.MediaType;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_ADMINISTRATOR;
import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_REQUESTER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration",
        "server.address=0.0.0.0"
})
@AutoConfigureMockMvc
@ActiveProfiles({"mysql", "d6-local"})
class TicketControllerTests {

    @MockitoBean(name = "dataSource")
    private com.zaxxer.hikari.HikariDataSource dataSource;

    private static final String VALID_BODY = """
            {"title":"  Printer offline  ","description":"  Cannot print.  ","categoryId":1}
            """;
    private static final String STATUS_PATH = "/api/tickets/{id}/status";
    private static final String HISTORY_PATH = "/api/tickets/{id}/history";
    private static final String START_BODY = "{\"status\":\"In Progress\"}";
    private static final String PRIVATE_DATABASE_DIAGNOSTIC = "UPDATE tickets SQLSTATE 40001 test_user@127.0.0.1";

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TransactionConfiguration {
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private TomcatServletWebServerFactory webServerFactory;

    @MockitoBean
    private CategoryRepository categoryRepository;

    @MockitoBean
    private TicketRepository ticketRepository;

    @MockitoBean
    private D6DatabaseGuard databaseGuard;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private StatusHistoryRepository history;

    @MockitoBean
    private PlatformTransactionManager transactions;

    @Autowired
    private TicketService ticketService;

    @BeforeEach
    void useIsolatedTransactions() {
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
    }

    @ParameterizedTest
    @CsvSource({"New,In Progress", "In Progress,Resolved"})
    void administratorUpdatesStatusThroughTheTransactionProxy(String from, String to) throws Exception {
        assertThat(AopUtils.isAopProxy(ticketService)).isTrue();
        stubLockedTicket(from);
        mvc.perform(update(1006L, "{\"status\":\"" + to + "\"}").with(administrator()).with(csrf())
                        .header("X-User-Id", "2").header("changedBy", "2")
                        .queryParam("changedBy", "2").queryParam("status", "New"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1006))
                .andExpect(jsonPath("$.createdBy").value(1))
                .andExpect(jsonPath("$.status").value(to));
        var saved = org.mockito.ArgumentCaptor.forClass(StatusHistory.class);
        var ordered = inOrder(transactions, databaseGuard, ticketRepository, history);
        ordered.verify(transactions).getTransaction(any());
        ordered.verify(databaseGuard).requireIsolatedDatabase();
        ordered.verify(ticketRepository).findByIdForUpdate(1006L);
        ordered.verify(ticketRepository).flush();
        ordered.verify(history).save(saved.capture());
        ordered.verify(history).flush();
        ordered.verify(transactions).commit(any());
        assertThat(saved.getValue().getChangedBy()).isEqualTo(3L);
        assertThat(saved.getValue().getFromStatus()).isEqualTo(from);
        assertThat(saved.getValue().getToStatus()).isEqualTo(to);
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L})
    void requesterCannotUpdateOwnOrForeignTicketEvenWithCsrf(long requesterId) throws Exception {
        for (long id : new long[]{1006L, 1007L}) {
            mvc.perform(update(id, START_BODY).with(requester(requesterId)).with(csrf()))
                    .andExpect(status().isForbidden());
        }
        verifyNoStatusWrite();
    }

    @Test
    void missingOrWrongCsrfBlocksEvenAnAdministrator() throws Exception {
        for (RequestPostProcessor actor : List.of(administrator(), requester(1L))) {
            mvc.perform(update(1006L, START_BODY).with(actor)).andExpect(status().isForbidden());
            mvc.perform(update(1006L, START_BODY).with(actor).with(csrf().useInvalidToken()))
                    .andExpect(status().isForbidden());
        }
        verifyNoStatusWrite();
    }

    @Test
    void anonymousStatusUpdateNeedsBothCsrfAndAuthentication() throws Exception {
        mvc.perform(update(1006L, START_BODY).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(update(1006L, START_BODY)).andExpect(status().isForbidden());
        verifyNoStatusWrite();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "wrong", "9223372036854775808"})
    void invalidStatusUpdateIdIsBadRequest(String id) throws Exception {
        mvc.perform(update(id, START_BODY).with(administrator()).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verifyNoStatusWrite();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "null", "[]", "{}", "{\"status\":null}", "{\"status\":1}",
            "{\"status\":1.0}", "{\"status\":true}", "{\"status\":[]}", "{\"status\":{}}",
            "{\"status\":\"\"}", "{\"status\":\" \"}", "{\"status\":\"new\"}",
            "{\"status\":\"Unknown\"}", "{\"status\":\" In Progress\"}",
            "{\"status\":\"New\",\"status\":\"Resolved\"}", "{\"status\":\"New\"} {}"})
    void rejectsInvalidStatusJsonAndValues(String body) throws Exception {
        mvc.perform(update(1006L, body).with(administrator()).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verifyNoStatusWrite();
    }

    @ParameterizedTest
    @ValueSource(strings = {"changedBy", "changed_by", "createdBy", "userId", "fromStatus", "from_status",
            "changed_at", "other"})
    void rejectsExtraStatusUpdateFields(String field) throws Exception {
        mvc.perform(update(1006L, "{\"status\":\"In Progress\",\"" + field + "\":2}")
                        .with(administrator()).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Expected a JSON object containing only status as a string."));
        verifyNoStatusWrite();
    }

    @Test
    void missingTicketReturns404() throws Exception {
        mvc.perform(update(1006L, START_BODY).with(administrator()).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verifyNoInteractions(history);
    }

    @Test
    void knownButDisallowedTargetReturns409() throws Exception {
        stubLockedTicket("In Progress");
        mvc.perform(update(1006L, "{\"status\":\"New\"}").with(administrator()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.fromStatus").value("In Progress"))
                .andExpect(jsonPath("$.toStatus").value("New"));
        verifyNoInteractions(history);
    }

    @Test
    void guardFailureIs503AndPreventsRepositoryAccess() throws Exception {
        doThrow(new D6DatabaseGuard.Rejected(PRIVATE_DATABASE_DIAGNOSTIC))
                .when(databaseGuard).requireIsolatedDatabase();
        expectStatusFailure(503);
        verifyNoInteractions(ticketRepository, history);
    }

    @ParameterizedTest
    @ValueSource(ints = {1205, 1213})
    void nestedMysqlLockErrorsReturn503WithoutRetry(int vendorCode) throws Exception {
        when(ticketRepository.findByIdForUpdate(1006L)).thenThrow(new DataIntegrityViolationException(
                PRIVATE_DATABASE_DIAGNOSTIC, new SQLException(PRIVATE_DATABASE_DIAGNOSTIC, "HY000", vendorCode)));
        expectStatusFailure(503);
        verify(ticketRepository).findByIdForUpdate(1006L);
        verifyNoInteractions(history);
    }

    @Test
    void translatedLockAcquisitionFailureReturns503() throws Exception {
        when(ticketRepository.findByIdForUpdate(1006L))
                .thenThrow(new CannotAcquireLockException(PRIVATE_DATABASE_DIAGNOSTIC));
        expectStatusFailure(503);
        verifyNoInteractions(history);
    }

    @Test
    void genericPersistenceErrorWithSimilarSqlStateRemains500() throws Exception {
        stubLockedTicket("New");
        when(history.save(any(StatusHistory.class))).thenThrow(new DataIntegrityViolationException(
                PRIVATE_DATABASE_DIAGNOSTIC, new SQLException(PRIVATE_DATABASE_DIAGNOSTIC, "40001", 1452)));
        expectStatusFailure(500);
        verify(transactions).rollback(any());
        verify(history).save(any(StatusHistory.class));
        verifyNoMoreInteractions(history);
    }

    @ParameterizedTest
    @CsvSource({"0,500", "1213,503"})
    void errorAtTransactionCommitCannotReturnSuccess(int vendorCode, int httpStatus) throws Exception {
        stubLockedTicket("New");
        doThrow(new TransactionSystemException(PRIVATE_DATABASE_DIAGNOSTIC,
                new SQLException(PRIVATE_DATABASE_DIAGNOSTIC, "HY000", vendorCode)))
                .when(transactions).commit(any());
        expectStatusFailure(httpStatus);
        var ordered = inOrder(ticketRepository, history, transactions);
        ordered.verify(ticketRepository).flush();
        ordered.verify(history).save(any(StatusHistory.class));
        ordered.verify(history).flush();
        ordered.verify(transactions).commit(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"history", "attachments", "extra/path", "status/extra"})
    void statusPermissionDoesNotOpenOtherPatchPaths(String path) throws Exception {
        mvc.perform(patch("/api/tickets/1006/" + path).with(administrator()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(START_BODY))
                .andExpect(status().isForbidden());
        verifyNoStatusWrite();
    }

    @Test
    void otherMethodsCannotUseTheStatusEndpoint() throws Exception {
        mvc.perform(get(STATUS_PATH, 1006L).with(administrator())).andExpect(status().isForbidden());
        mvc.perform(post(STATUS_PATH, 1006L).with(requester(1L)).with(csrf()))
                .andExpect(status().isForbidden());
        verifyNoStatusWrite();
    }

    private static MockHttpServletRequestBuilder update(Object id, String body) {
        return patch(STATUS_PATH, id).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private void stubLockedTicket(String from) {
        Ticket ticket = listedTicket(1006L, 1L, 11);
        ticket.changeStatus(from);
        when(ticketRepository.findByIdForUpdate(1006L)).thenReturn(Optional.of(ticket));
    }

    private void expectStatusFailure(int code) throws Exception {
        mvc.perform(update(1006L, START_BODY).with(administrator()).with(csrf()))
                .andExpect(status().is(code))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(code))
                .andExpect(content().string(not(containsString("UPDATE tickets"))))
                .andExpect(content().string(not(containsString("40001"))))
                .andExpect(content().string(not(containsString("test_user"))))
                .andExpect(content().string(not(containsString("127.0.0.1"))))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    private void verifyNoStatusWrite() {
        verifyNoInteractions(databaseGuard, ticketRepository, history);
    }

    @Test
    void rejectsCreateWith503WhenTheDatabaseCannotBeVerified() throws Exception {
        doThrow(new D6DatabaseGuard.Rejected("Internal connection diagnostic"))
                .when(databaseGuard).requireIsolatedDatabase();

        submit(VALID_BODY)
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.detail").value("The isolated D6 database could not be verified."));
        verifyNoInteractions(categoryRepository, ticketRepository);
    }

    @Test
    void rejectsDetailWith503WhenTheDatabaseCannotBeVerified() throws Exception {
        doThrow(new D6DatabaseGuard.Rejected("Internal connection diagnostic"))
                .when(databaseGuard).requireIsolatedDatabase();

        mvc.perform(get("/api/tickets/1004").with(requester(1L)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("The isolated D6 database could not be verified."));
        verifyNoInteractions(ticketRepository);
    }

    @Test
    void rejectsListWith503WhenTheDatabaseCannotBeVerified() throws Exception {
        doThrow(new D6DatabaseGuard.Rejected("Internal connection diagnostic"))
                .when(databaseGuard).requireIsolatedDatabase();

        mvc.perform(get("/api/tickets").with(administrator()))
                .andExpect(status().isServiceUnavailable());
        verifyNoInteractions(ticketRepository);
    }

    @Test
    void forcesIpv4LoopbackEvenWithWildcardServerAddressConfigured() {
        assertThat(webServerFactory.getAddress().getHostAddress()).isEqualTo("127.0.0.1");
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L})
    void createsTicketWithLocationAndServerValuesDespiteForgedHeadersAndParameters(long owner) throws Exception {
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(call -> {
            Ticket saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 1005L);
            return saved;
        });

        mvc.perform(post("/api/tickets")
                        .with(requester(owner))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY)
                        .header("X-User-Id", "3").header("createdBy", "3")
                        .queryParam("createdBy", "3").queryParam("ownerId", "3").queryParam("status", "Resolved"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/tickets/1005"))
                .andExpect(jsonPath("$.id").value(1005))
                .andExpect(jsonPath("$.title").value("Printer offline"))
                .andExpect(jsonPath("$.description").value("Cannot print."))
                .andExpect(jsonPath("$.categoryId").value(1))
                .andExpect(jsonPath("$.createdBy").value((int) owner))
                .andExpect(jsonPath("$.status").value("New"))
                .andExpect(jsonPath("$.createdAt").value(endsWith("Z")));
    }

    @Test
    void administratorCannotCreateEvenWithValidCsrf() throws Exception {
        mvc.perform(post("/api/tickets").with(administrator()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(categoryRepository, ticketRepository, databaseGuard);
    }

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                Arguments.of("title", null), Arguments.of("title", ""),
                Arguments.of("title", " \t\n"), Arguments.of("title", "x".repeat(201)),
                Arguments.of("description", null), Arguments.of("description", ""),
                Arguments.of("description", " \t\n"), Arguments.of("description", "x".repeat(10_001)),
                Arguments.of("categoryId", null), Arguments.of("categoryId", 0),
                Arguments.of("categoryId", -1));
    }

    @ParameterizedTest(name = "invalid {0} returns 400 [{index}]")
    @MethodSource("invalidFields")
    void rejectsInvalidFieldsBeforeRepositoryAccess(String field, Object value) throws Exception {
        ObjectNode body = (ObjectNode) mapper.readTree(VALID_BODY);
        if (value == null) {
            body.remove(field);
        } else {
            body.set(field, mapper.valueToTree(value));
        }

        submit(body.toString())
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors." + field).isString());
        verifyNoInteractions(categoryRepository, ticketRepository);
    }

    @Test
    void rejectsUnknownCategory() throws Exception {
        when(categoryRepository.existsById(99L)).thenReturn(false);
        submit("""
                {"title":"Printer offline","description":"Cannot print.","categoryId":99}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.categoryId").value("Category does not exist."));
        verifyNoInteractions(ticketRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"createdBy\":2", "\"createdBy\":3", "\"ownerId\":2", "\"userId\":3",
            "\"status\":\"Resolved\"", "\"id\":1001",
            "\"createdAt\":\"2000-01-01T00:00:00Z\""
    })
    void rejectsServerOwnedJsonFields(String extraField) throws Exception {
        submit("""
                {"title":"Printer offline","description":"Cannot print.","categoryId":1,%s}
                """.formatted(extraField))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(startsWith("Expected a JSON object")));
        verifyNoInteractions(categoryRepository, ticketRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{", "null", "[]",
            "{\"title\":\"x\",\"description\":\"y\",\"categoryId\":\"1\"}",
            "{\"title\":\"x\",\"description\":\"y\",\"categoryId\":1.5}",
            "{\"title\":1,\"description\":\"y\",\"categoryId\":1}",
            "{\"title\":\"x\",\"description\":true,\"categoryId\":1}",
            "{\"title\":\"x\",\"description\":\"y\",\"categoryId\":1,\"categoryId\":2}",
            "{\"title\":\"x\",\"description\":\"y\",\"categoryId\":1} {}"
    })
    void rejectsMalformedOrWronglyTypedJson(String body) throws Exception {
        submit(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(startsWith("Expected a JSON object")));
        verifyNoInteractions(categoryRepository, ticketRepository);
    }

    @Test
    void returnsOwnedTicketDetail() throws Exception {
        Ticket ticket = Ticket.open("Printer offline", "Cannot print.", 1L, 1L,
                LocalDateTime.of(2026, 11, 10, 1, 2, 3));
        ReflectionTestUtils.setField(ticket, "id", 1005L);
        when(ticketRepository.findByIdAndCreatedBy(1005L, 1L)).thenReturn(Optional.of(ticket));

        mvc.perform(get("/api/tickets/1005").with(requester(1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1005))
                .andExpect(jsonPath("$.title").value("Printer offline"))
                .andExpect(jsonPath("$.createdBy").value(1))
                .andExpect(jsonPath("$.createdAt").value("2026-11-10T01:02:03Z"));
    }

    @ParameterizedTest
    @ValueSource(longs = {9999L, 1002L})
    void returns404WhenTicketIsMissingOrOwnedByAnotherUser(long id) throws Exception {
        when(ticketRepository.findByIdAndCreatedBy(id, 1L)).thenReturn(Optional.empty());

        mvc.perform(get("/api/tickets/{id}", id).with(requester(1L))
                        .header("X-User-Id", "2").queryParam("ownerId", "2"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(""));
        verify(ticketRepository).findByIdAndCreatedBy(id, 1L);
        verifyNoMoreInteractions(ticketRepository);
    }

    @ParameterizedTest
    @CsvSource({"1, 1004, 1001", "2, 1001, 1004"})
    void requesterDetailsQueryUsesTheCurrentOwnerForOwnAndForeignIds(long owner, long ownId, long foreignId)
            throws Exception {
        when(ticketRepository.findByIdAndCreatedBy(ownId, owner)).thenReturn(Optional.of(listedTicket(ownId, owner, 10)));
        when(ticketRepository.findByIdAndCreatedBy(foreignId, owner)).thenReturn(Optional.empty());

        mvc.perform(get("/api/tickets/{id}", ownId).with(requester(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.createdBy").value((int) owner));
        mvc.perform(get("/api/tickets/{id}", foreignId).with(requester(owner)))
                .andExpect(status().isNotFound()).andExpect(content().string(""));
        verify(ticketRepository).findByIdAndCreatedBy(ownId, owner);
        verify(ticketRepository).findByIdAndCreatedBy(foreignId, owner);
        verifyNoMoreInteractions(ticketRepository);
    }

    @ParameterizedTest
    @CsvSource({"1004, 1", "1001, 2"})
    void administratorCanReadTicketsFromBothOwners(long id, long owner) throws Exception {
        when(ticketRepository.findById(id)).thenReturn(Optional.of(listedTicket(id, owner, 10)));

        mvc.perform(get("/api/tickets/{id}", id).with(administrator()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.createdBy").value((int) owner));
        verify(ticketRepository).findById(id);
        verifyNoMoreInteractions(ticketRepository);
    }

    @Test
    void administratorGets404ForMissingTicket() throws Exception {
        mvc.perform(get("/api/tickets/9999").with(administrator()))
                .andExpect(status().isNotFound()).andExpect(content().string(""));
        verify(ticketRepository).findById(9999L);
    }

    @ParameterizedTest
    @CsvSource({"1, 1004, 1003", "2, 1002, 1001"})
    void requesterListReturnsOnlyTheirTicketsInRepositoryOrder(long owner, long firstId, long secondId) throws Exception {
        when(ticketRepository.findAllByCreatedByOrderByCreatedAtDescIdDesc(owner))
                .thenReturn(List.of(listedTicket(firstId, owner, 10), listedTicket(secondId, owner, 10)));

        mvc.perform(get("/api/tickets").with(requester(owner)).queryParam("createdBy", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) firstId, (int) secondId)))
                .andExpect(jsonPath("$[*].createdBy", contains((int) owner, (int) owner)));
        verify(ticketRepository).findAllByCreatedByOrderByCreatedAtDescIdDesc(owner);
        verifyNoMoreInteractions(ticketRepository);
    }

    @Test
    void administratorListPreservesTimeAndIdOrderAcrossOwnersAndTheCompleteDto() throws Exception {
        when(ticketRepository.findAllByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(
                listedTicket(1002, 2, 11), listedTicket(1004, 1, 10),
                listedTicket(1003, 1, 10), listedTicket(1001, 2, 9)));

        mvc.perform(get("/api/tickets").with(administrator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(1002, 1004, 1003, 1001)))
                .andExpect(jsonPath("$[*].createdBy", contains(2, 1, 1, 2)))
                .andExpect(jsonPath("$[0].title").value("Printer offline"))
                .andExpect(jsonPath("$[0].description").value("Cannot print."))
                .andExpect(jsonPath("$[0].categoryId").value(1))
                .andExpect(jsonPath("$[0].status").value("New"))
                .andExpect(jsonPath("$[0].createdAt").value("2026-11-11T00:00:00Z"));
        verify(ticketRepository).findAllByOrderByCreatedAtDescIdDesc();
        verifyNoMoreInteractions(ticketRepository);
    }

    @Test
    void roleChecksRejectUnopenedMethodsAndOtherApis() throws Exception {
        mvc.perform(patch("/api/tickets/1004/status").with(requester(1L)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/tickets/1004").with(administrator()).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/tickets/1004").with(administrator()).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/unopened").with(requester(2L))).andExpect(status().isForbidden());
        mvc.perform(get("/api/unopened").with(administrator())).andExpect(status().isForbidden());
        verifyNoInteractions(ticketRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"history/extra", "attachments", "extra/path"})
    void getTicketSubresourcesAreDeniedBeforeRepositoryAccess(String subresource) throws Exception {
        String path = "/api/tickets/1001/" + subresource;
        mvc.perform(get(path).with(requester(2L))).andExpect(status().isForbidden());
        mvc.perform(get(path).with(administrator())).andExpect(status().isForbidden());
        verifyNoInteractions(databaseGuard, ticketRepository, history);
    }

    @ParameterizedTest
    @CsvSource({"1006,1", "1007,2"})
    void requesterReadsOwnHistoryWithOnlyTheSixContractFields(long ticketId, long owner) throws Exception {
        when(ticketRepository.findByIdAndCreatedBy(ticketId, owner))
                .thenReturn(Optional.of(listedTicket(ticketId, owner, 11)));
        when(history.findAllByTicketIdOrderByChangedAtDescIdDesc(ticketId))
                .thenReturn(List.of(historyRecord(ticketId)));

        mvc.perform(get(HISTORY_PATH, ticketId).with(requester(owner))
                        .queryParam("createdBy", "3").header("X-User-Id", "3"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        [{"id":12,"ticketId":%d,"changedBy":3,"fromStatus":"New",
                          "toStatus":"In Progress","changedAt":"2026-11-11T13:30:25.123456Z"}]
                        """.formatted(ticketId), JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @CsvSource({"1007,1", "1006,2"})
    void requesterGetsTheSame404ForOtherUsersAndMissingTickets(long foreignTicketId, long owner) throws Exception {
        for (long id : new long[]{foreignTicketId, 9999L}) {
            mvc.perform(get(HISTORY_PATH, id).with(requester(owner)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.detail").value("Ticket does not exist."));
            verify(ticketRepository).findByIdAndCreatedBy(id, owner);
        }
        verifyNoMoreInteractions(ticketRepository);
        verifyNoInteractions(history);
    }

    @ParameterizedTest
    @CsvSource({"1006,1", "1007,2"})
    void administratorCanReadEitherRequestersHistory(long ticketId, long owner) throws Exception {
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(listedTicket(ticketId, owner, 11)));
        when(history.findAllByTicketIdOrderByChangedAtDescIdDesc(ticketId))
                .thenReturn(List.of(historyRecord(ticketId)));

        mvc.perform(get(HISTORY_PATH, ticketId).with(administrator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ticketId").value(ticketId));
    }

    @Test
    void administratorGets404ForMissingParent() throws Exception {
        mvc.perform(get(HISTORY_PATH, 9999L).with(administrator()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Ticket does not exist."));
        verifyNoInteractions(history);
    }

    @Test
    void visibleTicketWithoutHistoryReturnsAnEmptyArray() throws Exception {
        when(ticketRepository.findByIdAndCreatedBy(1006L, 1L))
                .thenReturn(Optional.of(listedTicket(1006L, 1L, 11)));
        when(history.findAllByTicketIdOrderByChangedAtDescIdDesc(1006L)).thenReturn(List.of());

        mvc.perform(get(HISTORY_PATH, 1006L).with(requester(1L)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    @Test
    void anonymousAndUnrecognizedRoleCannotReadHistory() throws Exception {
        mvc.perform(get(HISTORY_PATH, 1006L)).andExpect(status().isUnauthorized());
        mvc.perform(get(HISTORY_PATH, 1006L).with(user("guest").roles("GUEST")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(databaseGuard, ticketRepository, history);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "invalid"})
    void rejectsInvalidHistoryId(String id) throws Exception {
        mvc.perform(get(HISTORY_PATH, id).with(requester(1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Ticket id must be a positive integer."));
        verifyNoInteractions(databaseGuard, ticketRepository, history);
    }

    @Test
    void historyReturns503WhenGuardRejectsTheConnection() throws Exception {
        doThrow(new D6DatabaseGuard.Rejected(PRIVATE_DATABASE_DIAGNOSTIC))
                .when(databaseGuard).requireIsolatedDatabase();
        mvc.perform(get(HISTORY_PATH, 1006L).with(administrator()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(not(containsString(PRIVATE_DATABASE_DIAGNOSTIC))));
        verifyNoInteractions(ticketRepository, history);
    }

    @Test
    void historyPermissionDoesNotOpenPost() throws Exception {
        mvc.perform(post(HISTORY_PATH, 1006L).with(administrator()).with(csrf()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(databaseGuard, ticketRepository, history);
    }

    private static StatusHistory historyRecord(long ticketId) {
        StatusHistory record = new StatusHistory(ticketId, 3L, "New", "In Progress",
                LocalDateTime.parse("2026-11-11T13:30:25.123456"));
        ReflectionTestUtils.setField(record, "id", 12L);
        return record;
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "invalid"})
    void rejectsInvalidDetailId(String id) throws Exception {
        mvc.perform(get("/api/tickets/{id}", id).with(requester(1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Ticket id must be a positive integer."));
        verifyNoInteractions(ticketRepository);
    }

    private ResultActions submit(String body) throws Exception {
        return mvc.perform(post("/api/tickets").with(requester(1L)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static Ticket listedTicket(long id, long owner, int day) {
        Ticket ticket = Ticket.open("Printer offline", "Cannot print.", 1L, owner, LocalDateTime.of(2026, 11, day, 0, 0));
        ReflectionTestUtils.setField(ticket, "id", id);
        return ticket;
    }

    private static RequestPostProcessor requester(long id) {
        return user(new ApplicationPrincipal(id, "test_requester_" + id, null,
                AuthorityUtils.createAuthorityList(ROLE_REQUESTER)));
    }

    private static RequestPostProcessor administrator() {
        return user(new ApplicationPrincipal(3L, "admin", null, AuthorityUtils.createAuthorityList(ROLE_ADMINISTRATOR)));
    }
}
