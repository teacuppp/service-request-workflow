package com.lowell.servicerequest;

import com.lowell.servicerequest.dto.CreateTicketRequest;
import com.lowell.servicerequest.dto.StatusHistoryResponse;
import com.lowell.servicerequest.dto.TicketResponse;
import com.lowell.servicerequest.dto.UpdateTicketStatusRequest;
import com.lowell.servicerequest.entity.StatusHistory;
import com.lowell.servicerequest.entity.Ticket;
import com.lowell.servicerequest.repository.CategoryRepository;
import com.lowell.servicerequest.repository.StatusHistoryRepository;
import com.lowell.servicerequest.repository.TicketRepository;
import com.lowell.servicerequest.security.ApplicationPrincipal;
import com.lowell.servicerequest.security.CurrentActorProvider;
import com.lowell.servicerequest.service.D6DatabaseGuard;
import com.lowell.servicerequest.service.TicketService;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.repository.query.parser.PartTree;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_ADMINISTRATOR;
import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_REQUESTER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class TicketServiceTests {

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final D6DatabaseGuard guard = mock(D6DatabaseGuard.class);
    private final StatusHistoryRepository history = mock(StatusHistoryRepository.class);
    private static final long TICKET_ID = 1006L;
    private static final long ADMIN_ID = 73L;
    private static final UpdateTicketStatusRequest START = new UpdateTicketStatusRequest("In Progress");

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L})
    void validatesNormalizedTextAndSavesServerOwnedFields(long owner) {
        authenticate(owner, ROLE_REQUESTER);
        String maxTitle = "T".repeat(200);
        String maxDescription = "D".repeat(10_000);
        when(categories.existsById(2L)).thenReturn(true);
        Instant before = Instant.now().minusMillis(1);
        when(tickets.save(any(Ticket.class))).thenAnswer(call -> {
            Ticket ticket = call.getArgument(0);
            assertThat(ticket.getId()).isNull();
            assertThat(ticket.getTitle()).isEqualTo(maxTitle);
            assertThat(ticket.getDescription()).isEqualTo(maxDescription);
            assertThat(ticket.getCategoryId()).isEqualTo(2L);
            assertThat(ticket.getCreatedBy()).isEqualTo(owner);
            assertThat(ticket.getStatus()).isEqualTo("New");
            assertThat(ticket.getCreatedAt().toInstant(ZoneOffset.UTC)).isBetween(before, Instant.now());
            ReflectionTestUtils.setField(ticket, "id", 1005L);
            return ticket;
        });

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            TicketResponse response = service(factory).create(new CreateTicketRequest(
                    " " + maxTitle + "\t", "\n" + maxDescription + " ", 2L));
            assertThat(response.id()).isEqualTo(1005L);
            assertThat(response.createdBy()).isEqualTo(owner);
            assertThat(response.createdAt().getNano() % 1_000).isZero();
        }
    }

    @Test
    void validatesDirectServiceCallsBeforeLookingUpCategory() {
        authenticate(1L, ROLE_REQUESTER);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).create(new CreateTicketRequest(" \t", "Details", 1L)))
                    .isInstanceOf(ConstraintViolationException.class);
        }
        verifyNoInteractions(categories, tickets);
    }

    @Test
    void administratorCannotCreateThroughTheService() {
        authenticate(3L, ROLE_ADMINISTRATOR);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).create(new CreateTicketRequest("Printer", "Offline", 1L)))
                    .isInstanceOf(AccessDeniedException.class);
        }
        verifyNoInteractions(guard, categories, tickets);
    }

    @Test
    void directServiceCallsRequireAnAuthenticatedApplicationActor() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            TicketService service = service(factory);
            assertThatThrownBy(() -> service.create(new CreateTicketRequest("Printer", "Offline", 1L)))
                    .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
            assertThatThrownBy(() -> service.findDetail(1004L))
                    .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
            assertThatThrownBy(service::findAll).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        }
        verifyNoInteractions(guard, categories, tickets);
    }

    @Test
    void requesterReadsUseOnlyOwnerScopedRepositoryMethodsAfterGuard() {
        authenticate(42L, ROLE_REQUESTER);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            TicketService service = service(factory);
            assertThat(service.findDetail(1004L)).isEmpty();
            assertThat(service.findAll()).isEmpty();
        }
        var ordered = inOrder(guard, tickets);
        ordered.verify(guard).requireIsolatedDatabase();
        ordered.verify(tickets).findByIdAndCreatedBy(1004L, 42L);
        ordered.verify(guard).requireIsolatedDatabase();
        ordered.verify(tickets).findAllByCreatedByOrderByCreatedAtDescIdDesc(42L);
        ordered.verifyNoMoreInteractions();
    }

    @Test
    void administratorReadsUseGlobalRepositoryMethodsAfterGuard() {
        authenticate(3L, ROLE_ADMINISTRATOR);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            TicketService service = service(factory);
            assertThat(service.findDetail(1001L)).isEmpty();
            assertThat(service.findAll()).isEmpty();
        }
        var ordered = inOrder(guard, tickets);
        ordered.verify(guard).requireIsolatedDatabase();
        ordered.verify(tickets).findById(1001L);
        ordered.verify(guard).requireIsolatedDatabase();
        ordered.verify(tickets).findAllByOrderByCreatedAtDescIdDesc();
        ordered.verifyNoMoreInteractions();
    }

    @Test
    void springDataDerivesListSortingAndOwnerPredicate() throws NoSuchMethodException {
        String requesterQuery = TicketRepository.class
                .getMethod("findAllByCreatedByOrderByCreatedAtDescIdDesc", Long.class).getName();
        String administratorQuery = TicketRepository.class.getMethod("findAllByOrderByCreatedAtDescIdDesc").getName();
        PartTree scoped = new PartTree(requesterQuery, Ticket.class);
        PartTree global = new PartTree(administratorQuery, Ticket.class);
        Sort expected = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

        assertThat(scoped.getSort()).isEqualTo(expected);
        assertThat(global.getSort()).isEqualTo(expected);
        assertThat(scoped.getParts().map(part -> part.getProperty().toDotPath()).toList()).containsExactly("createdBy");
        assertThat(global.hasPredicate()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void authorizesParentBeforeReadingHistoryAndPreservesRepositoryOrder(boolean administrator) {
        long owner = 42L;
        authenticate(administrator ? ADMIN_ID : owner, administrator ? ROLE_ADMINISTRATOR : ROLE_REQUESTER);
        Ticket parent = Ticket.open("Printer", "Offline", 1L, owner, LocalDateTime.of(2026, 11, 11, 0, 0));
        if (administrator) {
            when(tickets.findById(TICKET_ID)).thenReturn(Optional.of(parent));
        } else {
            when(tickets.findByIdAndCreatedBy(TICKET_ID, owner)).thenReturn(Optional.of(parent));
        }
        LocalDateTime tiedTime = LocalDateTime.parse("2026-11-11T13:30:25.123");
        when(history.findAllByTicketIdOrderByChangedAtDescIdDesc(TICKET_ID)).thenReturn(List.of(
                recordedHistory(13L, tiedTime, "In Progress", "Resolved"),
                recordedHistory(12L, tiedTime, "New", "In Progress")));

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            List<StatusHistoryResponse> responses = service(factory).findHistory(TICKET_ID);
            assertThat(responses).extracting(StatusHistoryResponse::id).containsExactly(13L, 12L);
            assertThat(responses).extracting(StatusHistoryResponse::changedAt)
                    .containsExactly("2026-11-11T13:30:25.123000Z", "2026-11-11T13:30:25.123000Z");
        }
        var ordered = inOrder(guard, tickets, history);
        ordered.verify(guard).requireIsolatedDatabase();
        if (administrator) {
            ordered.verify(tickets).findById(TICKET_ID);
        } else {
            ordered.verify(tickets).findByIdAndCreatedBy(TICKET_ID, owner);
        }
        ordered.verify(history).findAllByTicketIdOrderByChangedAtDescIdDesc(TICKET_ID);
        verifyNoMoreInteractions(guard, tickets, history);
        verifyNoInteractions(categories);
    }

    @ParameterizedTest
    @CsvSource({"1,1007,ROLE_REQUESTER", "2,1006,ROLE_REQUESTER", "1,9999,ROLE_REQUESTER",
            "73,9999,ROLE_ADMINISTRATOR"})
    void inaccessibleOrMissingParentDoesNotQueryHistory(long actorId, long ticketId, String role) {
        authenticate(actorId, role);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).findHistory(ticketId))
                    .isInstanceOf(TicketService.TicketNotFoundException.class);
        }
        if (role.equals(ROLE_REQUESTER)) {
            verify(tickets).findByIdAndCreatedBy(ticketId, actorId);
        } else {
            verify(tickets).findById(ticketId);
        }
        verifyNoMoreInteractions(tickets);
        verifyNoInteractions(history);
    }

    @Test
    void historyRejectsAnonymousAndInvalidIdBeforeTheGuard() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            TicketService service = service(factory);
            assertThatThrownBy(() -> service.findHistory(0L))
                    .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
            authenticate(1L, ROLE_REQUESTER);
            assertThatThrownBy(() -> service.findHistory(0L))
                    .isInstanceOf(TicketService.InvalidTicketIdException.class);
        }
        verifyNoInteractions(guard, tickets, history);
    }

    @Test
    void historyGuardFailurePreventsBothRepositoryQueries() {
        authenticate(1L, ROLE_REQUESTER);
        doThrow(new D6DatabaseGuard.Rejected("test rejection")).when(guard).requireIsolatedDatabase();
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).findHistory(TICKET_ID))
                    .isInstanceOf(D6DatabaseGuard.Rejected.class);
        }
        verifyNoInteractions(tickets, history);
    }

    @Test
    void springDataDerivesTicketIdPredicateAndBothHistorySortKeys() throws NoSuchMethodException {
        String query = StatusHistoryRepository.class.getMethod(
                "findAllByTicketIdOrderByChangedAtDescIdDesc", Long.class).getName();
        PartTree tree = new PartTree(query, StatusHistory.class);
        assertThat(tree.getParts().map(part -> part.getProperty().toDotPath()).toList()).containsExactly("ticketId");
        assertThat(tree.getSort()).isEqualTo(Sort.by(Sort.Order.desc("changedAt"), Sort.Order.desc("id")));
    }

    @Test
    void historyTimeAlwaysHasSixDigitsEvenAtAWholeSecond() {
        StatusHistory record = recordedHistory(12L, LocalDateTime.parse("2026-11-11T13:30:25"),
                "New", "In Progress");
        assertThat(StatusHistoryResponse.from(record).changedAt()).isEqualTo("2026-11-11T13:30:25.000000Z");
    }

    private static StatusHistory recordedHistory(long id, LocalDateTime time, String from, String to) {
        StatusHistory record = new StatusHistory(TICKET_ID, ADMIN_ID, from, to, time);
        ReflectionTestUtils.setField(record, "id", id);
        return record;
    }

    @ParameterizedTest
    @CsvSource({"New,In Progress", "In Progress,Resolved"})
    void writesTicketBeforeSavingHistoryWithServerOwnedFields(String from, String to) {
        authenticate(ADMIN_ID, ROLE_ADMINISTRATOR);
        Ticket ticket = lockedTicket(from);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(service(factory).updateStatus(TICKET_ID, new UpdateTicketStatusRequest(to)).status())
                    .isEqualTo(to);
        }

        var captured = org.mockito.ArgumentCaptor.forClass(StatusHistory.class);
        var ordered = inOrder(guard, tickets, history);
        ordered.verify(guard).requireIsolatedDatabase();
        ordered.verify(tickets).findByIdForUpdate(TICKET_ID);
        ordered.verify(tickets).flush();
        ordered.verify(history).save(captured.capture());
        ordered.verify(history).flush();
        ordered.verifyNoMoreInteractions();
        StatusHistory record = captured.getValue();
        assertThat(ticket.getStatus()).isEqualTo(to);
        assertThat(record.getTicketId()).isEqualTo(TICKET_ID);
        assertThat(record.getChangedBy()).isEqualTo(ADMIN_ID);
        assertThat(record.getFromStatus()).isEqualTo(from);
        assertThat(record.getToStatus()).isEqualTo(to);
        assertThat(record.getChangedAt()).isEqualTo(LocalDateTime.parse("2026-11-11T02:03:04.123456"));
    }

    @ParameterizedTest
    @CsvSource({"New,New", "New,Resolved", "In Progress,New", "In Progress,In Progress",
            "Resolved,New", "Resolved,In Progress", "Resolved,Resolved"})
    void rejectsEachDisallowedPairWithoutChangingTicketOrWritingHistory(String from, String to) {
        authenticate(ADMIN_ID, ROLE_ADMINISTRATOR);
        Ticket ticket = lockedTicket(from);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).updateStatus(TICKET_ID, new UpdateTicketStatusRequest(to)))
                    .isInstanceOfSatisfying(TicketService.InvalidStatusTransitionException.class, failure -> {
                        assertThat(failure.getFromStatus()).isEqualTo(from);
                        assertThat(failure.getToStatus()).isEqualTo(to);
                    });
        }
        assertThat(ticket.getStatus()).isEqualTo(from);
        verify(tickets, never()).flush();
        verifyNoInteractions(history);
    }

    @Test
    void requesterAndInvalidAdministratorCannotWriteThroughTheService() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            TicketService service = service(factory);
            assertThatThrownBy(() -> service.updateStatus(TICKET_ID, START))
                    .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
            authenticate(1L, ROLE_REQUESTER);
            assertThatThrownBy(() -> service.updateStatus(TICKET_ID, START)).isInstanceOf(AccessDeniedException.class);
            authenticate(0L, ROLE_ADMINISTRATOR);
            assertThatThrownBy(() -> service.updateStatus(TICKET_ID, START)).isInstanceOf(AccessDeniedException.class);
        }
        verifyNoInteractions(guard, tickets, history);
    }

    @Test
    void rejectedDatabaseTargetStopsBeforeLockingOrWriting() {
        authenticate(ADMIN_ID, ROLE_ADMINISTRATOR);
        doThrow(new D6DatabaseGuard.Rejected("test rejection")).when(guard).requireIsolatedDatabase();
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).updateStatus(TICKET_ID, START))
                    .isInstanceOf(D6DatabaseGuard.Rejected.class);
        }
        verifyNoInteractions(tickets, history);
    }

    @Test
    void missingTicketDoesNotWriteHistory() {
        authenticate(ADMIN_ID, ROLE_ADMINISTRATOR);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).updateStatus(TICKET_ID, START))
                    .isInstanceOf(TicketService.TicketNotFoundException.class);
        }
        verify(tickets, never()).flush();
        verifyNoInteractions(history);
    }

    @Test
    void ticketFlushFailurePreventsHistorySave() {
        authenticate(ADMIN_ID, ROLE_ADMINISTRATOR);
        lockedTicket("New");
        var failure = new DataIntegrityViolationException("test ticket flush failure");
        doThrow(failure).when(tickets).flush();
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).updateStatus(TICKET_ID, START)).isSameAs(failure);
        }
        verifyNoInteractions(history);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void historySaveOrFlushFailurePropagates(boolean failOnSave) {
        authenticate(ADMIN_ID, ROLE_ADMINISTRATOR);
        lockedTicket("New");
        var failure = new DataIntegrityViolationException("test history write failure");
        if (failOnSave) {
            when(history.save(any(StatusHistory.class))).thenThrow(failure);
        } else {
            doThrow(failure).when(history).flush();
        }
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertThatThrownBy(() -> service(factory).updateStatus(TICKET_ID, START)).isSameAs(failure);
        }
        var ordered = inOrder(tickets, history);
        ordered.verify(tickets).flush();
        ordered.verify(history).save(any(StatusHistory.class));
        if (failOnSave) {
            verify(history, never()).flush();
        } else {
            ordered.verify(history).flush();
        }
    }

    private Ticket lockedTicket(String status) {
        Ticket ticket = Ticket.open("Printer", "Offline", 1L, 1L, LocalDateTime.of(2026, 11, 11, 0, 0));
        ReflectionTestUtils.setField(ticket, "id", TICKET_ID);
        ticket.changeStatus(status);
        when(tickets.findByIdForUpdate(TICKET_ID)).thenReturn(Optional.of(ticket));
        return ticket;
    }

    private TicketService service(ValidatorFactory factory) {
        Clock clock = Clock.fixed(Instant.parse("2026-11-11T02:03:04.123456789Z"), ZoneId.of("Asia/Shanghai"));
        return new TicketService(tickets, categories, new CurrentActorProvider(), factory.getValidator(), guard,
                history, clock);
    }

    private static void authenticate(long id, String role) {
        ApplicationPrincipal principal = new ApplicationPrincipal(id, "test_user_" + id, null,
                AuthorityUtils.createAuthorityList(role));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
    }
}
