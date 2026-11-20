package com.lowell.servicerequest.service;

import com.lowell.servicerequest.config.DatabaseSettings;
import com.mysql.cj.conf.PropertyDefinitions.SslMode;
import com.mysql.cj.Session;
import com.mysql.cj.conf.PropertyKey;
import com.mysql.cj.conf.RuntimeProperty;
import com.mysql.cj.jdbc.JdbcPropertySet;
import com.mysql.cj.jdbc.JdbcConnection;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.engine.jdbc.spi.JdbcCoordinator;
import org.hibernate.resource.jdbc.spi.LogicalConnectionImplementor;
import org.hibernate.resource.jdbc.spi.PhysicalConnectionHandlingMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class D10DatabaseGuardTests {

    private static final DatabaseSettings.Identity EXPECTED = new DatabaseSettings.Identity(
            "fixture_d10_db", "fixture_d10", "192.0.2.13", "10000000-0000-4000-8000-000000000010");
    private final D10DatabaseGuard guard = new D10DatabaseGuard(EXPECTED);
    private final EntityManagerFactory factory = mock(EntityManagerFactory.class);
    private final EntityManager manager = mock(EntityManager.class);
    private final LogicalConnectionImplementor logical = mock(LogicalConnectionImplementor.class);
    private final Connection connection = mock(Connection.class);
    private final JdbcConnection mysql = mock(JdbcConnection.class);
    private RuntimeProperty<SslMode> sslMode;
    private final Statement statement = mock(Statement.class);
    private final ResultSet identity = mock(ResultSet.class);
    private final ResultSet tls = mock(ResultSet.class);

    @BeforeEach
    @SuppressWarnings("unchecked")
    void prepareTransaction() throws SQLException {
        ReflectionTestUtils.setField(guard, "entityManager", manager);
        when(manager.getEntityManagerFactory()).thenReturn(factory);
        when(manager.isJoinedToTransaction()).thenReturn(true);
        JdbcCoordinator coordinator = mock(JdbcCoordinator.class);
        // Use a JDK proxy for Hibernate SPI annotated generics, as in the D6 guard tests.
        SessionImplementor session = (SessionImplementor) Proxy.newProxyInstance(
                SessionImplementor.class.getClassLoader(), new Class<?>[]{SessionImplementor.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("getJdbcCoordinator")) {
                        return coordinator;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        when(manager.unwrap(SessionImplementor.class)).thenReturn(session);
        when(coordinator.getLogicalConnection()).thenReturn(logical);
        when(logical.getConnectionHandlingMode()).thenReturn(PhysicalConnectionHandlingMode.DELAYED_ACQUISITION_AND_RELEASE_AFTER_TRANSACTION);
        when(logical.getPhysicalConnection()).thenReturn(connection);
        when(logical.isPhysicallyConnected()).thenReturn(true);
        when(connection.unwrap(JdbcConnection.class)).thenReturn(mysql);
        JdbcPropertySet properties = mock(JdbcPropertySet.class);
        sslMode = mock(RuntimeProperty.class);
        when(mysql.getPropertySet()).thenReturn(properties);
        when(properties.<SslMode>getEnumProperty(PropertyKey.sslMode)).thenReturn(sslMode);
        when(sslMode.getValue()).thenReturn(SslMode.VERIFY_IDENTITY);
        RuntimeProperty<Boolean> fallback = mock(RuntimeProperty.class);
        when(fallback.getValue()).thenReturn(false);
        when(properties.getBooleanProperty(PropertyKey.fallbackToSystemTrustStore)).thenReturn(fallback);
        Session mysqlSession = mock(Session.class);
        when(mysql.getSession()).thenReturn(mysqlSession);
        when(mysqlSession.isSSLEstablished()).thenReturn(true);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid")).thenReturn(identity);
        when(identity.next()).thenReturn(true, false);
        when(identity.getString(1)).thenReturn(EXPECTED.account());
        when(identity.getString(2)).thenReturn(EXPECTED.schema());
        when(identity.getString(3)).thenReturn(EXPECTED.serverUuid());
        when(statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")).thenReturn(tls);
        when(tls.next()).thenReturn(true, false);
        when(tls.getString(2)).thenReturn("TLS_AES_128_GCM_SHA256");
        var holder = new EntityManagerHolder(manager);
        holder.setSynchronizedWithTransaction(true);
        TransactionSynchronizationManager.bindResource(factory, holder);
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.unbindResourceIfPossible(factory);
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void verifiesIdentityAndCipherOnTheSameTransactionConnection() throws SQLException {
        assertThatCode(guard::requireIsolatedDatabase).doesNotThrowAnyException();
        var queries = inOrder(connection, statement);
        queries.verify(connection).createStatement();
        queries.verify(statement).executeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid");
        queries.verify(statement).executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void rejectsWrongAccountDatabaseOrUuid(int column) throws SQLException {
        when(identity.getString(column)).thenReturn("unexpected");
        assertThatThrownBy(guard::requireIsolatedDatabase).isInstanceOf(DatabaseGuard.Rejected.class);
        verify(statement, never()).executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void rejectsBlankCipher(String cipher) throws SQLException {
        when(tls.getString(2)).thenReturn(cipher);
        assertThatThrownBy(guard::requireIsolatedDatabase).isInstanceOf(DatabaseGuard.Rejected.class);
    }

    @Test
    void rejectsDriverTlsFallback() {
        when(sslMode.getValue()).thenReturn(SslMode.PREFERRED);
        assertThatThrownBy(guard::requireIsolatedDatabase).isInstanceOf(DatabaseGuard.Rejected.class);
        verifyNoInteractions(statement);
    }

    @Test
    void rejectsSqlFailureWithoutExposingDetails() throws SQLException {
        when(connection.createStatement()).thenThrow(new SQLException("private connection diagnostic"));
        assertThatThrownBy(guard::requireIsolatedDatabase).isInstanceOf(DatabaseGuard.Rejected.class)
                .hasMessage("Could not verify the transaction's D10 database connection.")
                .hasNoCause();
    }

    @Test
    void rejectsMissingTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        assertThatThrownBy(guard::requireIsolatedDatabase).isInstanceOf(DatabaseGuard.Rejected.class);
        verifyNoInteractions(connection);
    }

    @Test
    void rejectsConnectionSwitch() {
        when(logical.getPhysicalConnection()).thenReturn(connection, mock(Connection.class));
        assertThatThrownBy(guard::requireIsolatedDatabase).isInstanceOf(DatabaseGuard.Rejected.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void rejectsMissingExpectedUuid(String uuid) {
        assertThatThrownBy(() -> new DatabaseSettings.Identity(EXPECTED.schema(), EXPECTED.username(), EXPECTED.accountHost(), uuid))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(connection);
    }
}
