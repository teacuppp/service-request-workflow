package com.lowell.servicerequest;

import com.lowell.servicerequest.config.DatabaseSettings;
import com.lowell.servicerequest.dto.CreateTicketRequest;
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
import com.mysql.cj.Session;
import com.mysql.cj.conf.PropertyDefinitions.SslMode;
import com.mysql.cj.conf.PropertyKey;
import com.mysql.cj.conf.RuntimeProperty;
import com.mysql.cj.jdbc.JdbcConnection;
import com.mysql.cj.jdbc.JdbcPropertySet;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.NoResultException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.hibernate.engine.jdbc.spi.JdbcCoordinator;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.resource.jdbc.spi.LogicalConnectionImplementor;
import org.hibernate.resource.jdbc.spi.PhysicalConnectionHandlingMode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_ADMINISTRATOR;
import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_REQUESTER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class D6DatabaseGuardTests {

    private static final String ACCOUNT = "fixture_d6@127.0.0.1";
    private static final String DATABASE = "fixture_d6_db";
    private static final CreateTicketRequest REQUEST = new CreateTicketRequest("Wi-Fi", "Connection drops.", 1L);
    private static ValidatorFactory validatorFactory;

    private final EntityManagerFactory entityManagerFactory = mock(EntityManagerFactory.class);
    private final EntityManager transactionEntityManager = mock(EntityManager.class);
    private final EntityTransaction transaction = mock(EntityTransaction.class);
    private final LogicalConnectionImplementor logical = mock(LogicalConnectionImplementor.class);
    private final Connection connection = mock(Connection.class);
    private final Session mysqlSession = mock(Session.class);
    private final Query identityQuery = mock(Query.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final StatusHistoryRepository history = mock(StatusHistoryRepository.class);
    private static final String UUID = "10000000-0000-4000-8000-000000000006";
    private final D6DatabaseGuard guard = new D6DatabaseGuard(
            new DatabaseSettings.Identity(DATABASE, "fixture_d6", "127.0.0.1", UUID));

    private RuntimeProperty<SslMode> sslMode;
    private TicketService target;
    private TicketService service;

    @BeforeAll
    static void openValidatorFactory() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
    }

    @AfterAll
    static void closeValidatorFactory() {
        validatorFactory.close();
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void useRealSpringTransactionAdviceWithMockJpaAndJdbc() throws SQLException {
        when(entityManagerFactory.createEntityManager()).thenReturn(transactionEntityManager);
        when(transactionEntityManager.getTransaction()).thenReturn(transaction);
        when(transaction.isActive()).thenReturn(true);
        when(transactionEntityManager.isJoinedToTransaction()).thenReturn(true);
        JdbcCoordinator coordinator = mock(JdbcCoordinator.class);
        // A JDK proxy avoids bytecode generation for the Hibernate SPI's annotated generics.
        SessionImplementor session = (SessionImplementor) Proxy.newProxyInstance(
                SessionImplementor.class.getClassLoader(), new Class<?>[]{SessionImplementor.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("getJdbcCoordinator")) {
                        return coordinator;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        when(transactionEntityManager.unwrap(SessionImplementor.class)).thenReturn(session);
        when(coordinator.getLogicalConnection()).thenReturn(logical);
        when(logical.getConnectionHandlingMode()).thenReturn(
                PhysicalConnectionHandlingMode.DELAYED_ACQUISITION_AND_RELEASE_AFTER_TRANSACTION);
        when(logical.isPhysicallyConnected()).thenReturn(true);
        when(logical.getPhysicalConnection()).thenReturn(connection);

        JdbcConnection mysql = mock(JdbcConnection.class);
        JdbcPropertySet properties = mock(JdbcPropertySet.class);
        sslMode = mock(RuntimeProperty.class);
        when(connection.unwrap(JdbcConnection.class)).thenReturn(mysql);
        when(mysql.getPropertySet()).thenReturn(properties);
        when(properties.<SslMode>getEnumProperty(PropertyKey.sslMode)).thenReturn(sslMode);
        when(sslMode.getValue()).thenReturn(SslMode.VERIFY_IDENTITY);
        RuntimeProperty<Boolean> fallback = mock(RuntimeProperty.class);
        when(fallback.getValue()).thenReturn(false);
        when(properties.getBooleanProperty(PropertyKey.fallbackToSystemTrustStore)).thenReturn(fallback);
        when(mysql.getSession()).thenReturn(mysqlSession);
        when(mysqlSession.isSSLEstablished()).thenReturn(true);
        when(transactionEntityManager.createNativeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid")).thenReturn(identityQuery);
        when(identityQuery.getSingleResult()).thenReturn(new Object[]{ACCOUNT, DATABASE, UUID});

        ReflectionTestUtils.setField(guard, "entityManager",
                SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory));
        authenticate(1L, ROLE_REQUESTER);
        target = new TicketService(tickets, categories, new CurrentActorProvider(),
                validatorFactory.getValidator(), guard, history, Clock.systemUTC());
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.addAdvice(new TransactionInterceptor(new JpaTransactionManager(entityManagerFactory),
                new AnnotationTransactionAttributeSource()));
        service = (TicketService) proxy.getProxy();
    }

    @Test
    void matchingIdentityAllowsSaveWithTheSameTransactionBoundSessionAndConnection() {
        when(identityQuery.getSingleResult()).thenAnswer(call -> {
            assertBoundConnection();
            return new Object[]{ACCOUNT, DATABASE, UUID};
        });
        when(categories.existsById(1L)).thenReturn(true);
        when(tickets.save(any(Ticket.class))).thenAnswer(call -> {
            assertBoundConnection();
            Ticket ticket = call.getArgument(0);
            ReflectionTestUtils.setField(ticket, "id", 1005L);
            return ticket;
        });

        assertThat(service.create(REQUEST).id()).isEqualTo(1005L);
        InOrder ordered = inOrder(transaction, identityQuery, categories, tickets);
        ordered.verify(transaction).begin();
        ordered.verify(identityQuery).getSingleResult();
        ordered.verify(categories).existsById(1L);
        ordered.verify(tickets).save(any(Ticket.class));
        ordered.verify(transaction).commit();
    }

    @Test
    void updateUsesOneJpaTransactionAndTheVerifiedConnectionThroughCommit() {
        prepareStatusUpdate();
        assertThat(service.updateStatus(1006L, new UpdateTicketStatusRequest("In Progress")).status())
                .isEqualTo("In Progress");
        InOrder ordered = inOrder(transaction, identityQuery, tickets, history);
        ordered.verify(transaction).begin();
        ordered.verify(identityQuery).getSingleResult();
        ordered.verify(tickets).findByIdForUpdate(1006L);
        ordered.verify(tickets).flush();
        ordered.verify(history).save(any(StatusHistory.class));
        ordered.verify(history).flush();
        ordered.verify(transaction).commit();
    }

    @Test
    void historyFlushFailureExitsTheProxyAndRollsBackTheJpaTransaction() {
        prepareStatusUpdate();
        var failure = new PersistenceException("test history flush failure");
        doThrow(failure).when(history).flush();
        assertThatThrownBy(() -> service.updateStatus(1006L, new UpdateTicketStatusRequest("In Progress")))
                .isSameAs(failure);
        InOrder ordered = inOrder(tickets, history, transaction);
        ordered.verify(tickets).flush();
        ordered.verify(history).save(any(StatusHistory.class));
        ordered.verify(history).flush();
        ordered.verify(transaction).rollback();
        verify(transaction, never()).commit();
    }

    private void prepareStatusUpdate() {
        authenticate(73L, ROLE_ADMINISTRATOR);
        Ticket ticket = Ticket.open("Printer", "Offline", 1L, 1L, LocalDateTime.of(2026, 11, 11, 0, 0));
        ReflectionTestUtils.setField(ticket, "id", 1006L);
        when(tickets.findByIdForUpdate(1006L)).thenAnswer(call -> {
            assertBoundConnection();
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isFalse();
            return Optional.of(ticket);
        });
        doAnswer(call -> {
            assertBoundConnection();
            assertThat(ticket.getStatus()).isEqualTo("In Progress");
            return null;
        }).when(tickets).flush();
        when(history.save(any(StatusHistory.class))).thenAnswer(call -> {
            assertBoundConnection();
            return call.getArgument(0);
        });
        doAnswer(call -> {
            assertBoundConnection();
            return null;
        }).when(history).flush();
    }

    static Stream<Arguments> invalidIdentities() {
        return Stream.of(
                Arguments.of("D4 database", new Object[]{ACCOUNT, "other_fixture_db", UUID}),
                Arguments.of("wrong account", new Object[]{"other_fixture_user@127.0.0.1", DATABASE, UUID}),
                Arguments.of("wrong host", new Object[]{"fixture_d6@localhost", DATABASE, UUID}),
                Arguments.of("unexpected UUID", new Object[]{ACCOUNT, DATABASE, "unknown"}),
                Arguments.of("null database", new Object[]{ACCOUNT, null, UUID}),
                Arguments.of("empty result", null),
                Arguments.of("unexpected result shape", new Object[]{ACCOUNT}));
    }

    @ParameterizedTest(name = "rejects {0}")
    @MethodSource("invalidIdentities")
    void wrongOrMissingIdentityRejectsBeforeRepositoryCalls(String scenario, Object result) {
        when(identityQuery.getSingleResult()).thenReturn(result);
        assertRejectedWrite();
        verify(transaction).rollback();
    }

    @Test
    void missingRowAndQueryFailureRejectWritesWithoutExposingDriverText() {
        when(identityQuery.getSingleResult()).thenThrow(new NoResultException(),
                new PersistenceException("private driver diagnostic"));
        assertRejectedWrite();
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(D6DatabaseGuard.Rejected.class)
                .hasMessageNotContaining("private driver diagnostic");
        verifyNoInteractions(categories, tickets);
    }

    @Test
    void wrongDatabaseRejectsDetailBeforeReadingTickets() {
        when(identityQuery.getSingleResult()).thenReturn(new Object[]{ACCOUNT, "other_fixture_db", UUID});
        assertThatThrownBy(() -> service.findDetail(1004L)).isInstanceOf(D6DatabaseGuard.Rejected.class);
        verifyNoInteractions(tickets);
    }

    @Test
    void matchingIdentityAllowsDetailLookupInTheSameReadOnlyTransaction() {
        when(tickets.findByIdAndCreatedBy(1004L, 1L)).thenAnswer(call -> {
            assertBoundConnection();
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue();
            return Optional.empty();
        });

        assertThat(service.findDetail(1004L)).isEmpty();
        InOrder ordered = inOrder(identityQuery, tickets);
        ordered.verify(identityQuery).getSingleResult();
        ordered.verify(tickets).findByIdAndCreatedBy(1004L, 1L);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void guardedListUsesTheSameReadOnlyTransactionForBothRoles(boolean admin) {
        if (admin) {
            authenticate(3L, ROLE_ADMINISTRATOR);
            when(tickets.findAllByOrderByCreatedAtDescIdDesc()).thenAnswer(call -> emptyListInReadOnlyTransaction());
        } else {
            when(tickets.findAllByCreatedByOrderByCreatedAtDescIdDesc(1L))
                    .thenAnswer(call -> emptyListInReadOnlyTransaction());
        }

        assertThat(service.findAll()).isEmpty();
        InOrder ordered = inOrder(identityQuery, tickets);
        ordered.verify(identityQuery).getSingleResult();
        if (admin) {
            ordered.verify(tickets).findAllByOrderByCreatedAtDescIdDesc();
        } else {
            ordered.verify(tickets).findAllByCreatedByOrderByCreatedAtDescIdDesc(1L);
        }
        ordered.verifyNoMoreInteractions();
    }

    @Test
    void wrongDatabaseRejectsListBeforeReadingTickets() {
        when(identityQuery.getSingleResult()).thenReturn(new Object[]{ACCOUNT, "other_fixture_db", UUID});
        assertThatThrownBy(service::findAll).isInstanceOf(D6DatabaseGuard.Rejected.class);
        verifyNoInteractions(tickets);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void historyChecksParentAndReadsOnTheGuardedReadOnlyConnection(boolean administrator) {
        Ticket ticket = Ticket.open("Printer", "Offline", 1L, 1L, LocalDateTime.of(2026, 11, 11, 0, 0));
        if (administrator) {
            authenticate(3L, ROLE_ADMINISTRATOR);
            when(tickets.findById(1006L)).thenAnswer(call -> visibleParentInReadOnlyTransaction(ticket));
        } else {
            when(tickets.findByIdAndCreatedBy(1006L, 1L))
                    .thenAnswer(call -> visibleParentInReadOnlyTransaction(ticket));
        }
        when(history.findAllByTicketIdOrderByChangedAtDescIdDesc(1006L)).thenAnswer(call -> {
            assertBoundConnection();
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue();
            return List.of();
        });

        assertThat(service.findHistory(1006L)).isEmpty();
        InOrder ordered = inOrder(transaction, identityQuery, tickets, history);
        ordered.verify(transaction).begin();
        ordered.verify(identityQuery).getSingleResult();
        if (administrator) {
            ordered.verify(tickets).findById(1006L);
        } else {
            ordered.verify(tickets).findByIdAndCreatedBy(1006L, 1L);
        }
        ordered.verify(history).findAllByTicketIdOrderByChangedAtDescIdDesc(1006L);
        ordered.verify(transaction).commit();
        verifyNoMoreInteractions(tickets, history);
        verifyNoInteractions(categories);
    }

    @Test
    void historyRejectsWrongDatabaseBeforeEitherRepository() {
        when(identityQuery.getSingleResult()).thenReturn(new Object[]{ACCOUNT, "wrong_database", UUID});
        assertThatThrownBy(() -> service.findHistory(1006L)).isInstanceOf(D6DatabaseGuard.Rejected.class);
        verifyNoInteractions(tickets, history);
    }

    private Optional<Ticket> visibleParentInReadOnlyTransaction(Ticket ticket) {
        assertBoundConnection();
        assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue();
        return Optional.of(ticket);
    }

    @Test
    void noTransactionRejectsBeforeAnyIdentityQueryOrWrite() {
        assertThatThrownBy(() -> target.create(REQUEST)).isInstanceOf(D6DatabaseGuard.Rejected.class);
        verifyNoInteractions(identityQuery, categories, tickets);
    }

    @Test
    void unjoinedEntityManagerRejectsBeforeAnyIdentityQueryOrWrite() {
        when(transactionEntityManager.isJoinedToTransaction()).thenReturn(false);
        assertRejectedWrite();
        verifyNoInteractions(identityQuery);
    }

    @Test
    void statementReleaseModeRejectsBeforeAnyIdentityQueryOrWrite() {
        when(logical.getConnectionHandlingMode()).thenReturn(
                PhysicalConnectionHandlingMode.DELAYED_ACQUISITION_AND_RELEASE_AFTER_STATEMENT);
        assertRejectedWrite();
        verifyNoInteractions(identityQuery);
    }

    @Test
    void replacementConnectionRejectsBeforeAnyRepositoryCall() {
        when(logical.getPhysicalConnection()).thenReturn(connection, mock(Connection.class));
        assertRejectedWrite();
    }

    @Test
    void preferredModeIsRejectedEvenIfTheConnectionIsEncrypted() {
        when(sslMode.getValue()).thenReturn(SslMode.PREFERRED);
        assertRejectedWrite();
        verifyNoInteractions(identityQuery);
    }

    @Test
    void missingEncryptionIsRejectedBeforeAnyIdentityQueryOrWrite() {
        when(mysqlSession.isSSLEstablished()).thenReturn(false);
        assertRejectedWrite();
        verifyNoInteractions(identityQuery);
    }

    private void assertRejectedWrite() {
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(D6DatabaseGuard.Rejected.class);
        verifyNoInteractions(categories, tickets);
    }

    private List<Ticket> emptyListInReadOnlyTransaction() {
        assertBoundConnection();
        assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue();
        return List.of();
    }

    private static void authenticate(long id, String role) {
        ApplicationPrincipal principal = new ApplicationPrincipal(id, "test_user_" + id, null,
                AuthorityUtils.createAuthorityList(role));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
    }

    private void assertBoundConnection() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        EntityManagerHolder holder = (EntityManagerHolder) TransactionSynchronizationManager.getResource(entityManagerFactory);
        assertThat(holder.getEntityManager()).isSameAs(transactionEntityManager);
        assertThat(holder.getEntityManager().unwrap(SessionImplementor.class)
                .getJdbcCoordinator().getLogicalConnection().getPhysicalConnection()).isSameAs(connection);
    }
}
