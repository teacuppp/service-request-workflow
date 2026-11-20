package com.lowell.servicerequest.service;

import com.lowell.servicerequest.config.DatabaseSettings;
import com.mysql.cj.conf.PropertyDefinitions.SslMode;
import com.mysql.cj.jdbc.JdbcConnection;
import com.mysql.cj.jdbc.JdbcPropertySetImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class D12DemoDatabaseGuardTests {
    private static final DatabaseSettings.Identity EXPECTED = new DatabaseSettings.Identity(
            "fixture_reader_db", "fixture_reader", "192.0.2.10", "10000000-0000-4000-8000-000000000012");
    private final Connection connection = mock(Connection.class);
    private final JdbcConnection mysql = mock(JdbcConnection.class, RETURNS_DEEP_STUBS);
    private final Statement statement = mock(Statement.class);
    private final ResultSet identity = mock(ResultSet.class);
    private static final String ACCOUNT = " TO `fixture_reader`@`192.0.2.10`";

    @BeforeEach
    void configureDatabase() throws Exception {
        when(connection.unwrap(JdbcConnection.class)).thenReturn(mysql);
        tlsProperties(SslMode.VERIFY_IDENTITY, false);
        when(mysql.getSession().isSSLEstablished()).thenReturn(true);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid, VERSION()"))
                .thenReturn(identity);
        when(identity.next()).thenReturn(true, false);
        when(identity.getString(1)).thenReturn("fixture_reader@192.0.2.10");
        when(identity.getString(2)).thenReturn("fixture_reader_db");
        when(identity.getString(3)).thenReturn("10000000-0000-4000-8000-000000000012");
        when(identity.getString(4)).thenReturn("8.2.0");
        var version = mock(ResultSet.class);
        when(version.next()).thenReturn(true, false);
        when(version.getString(2)).thenReturn("TLSv1.3");
        when(statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_version'")).thenReturn(version);
        var cipher = mock(ResultSet.class);
        when(cipher.next()).thenReturn(true, false);
        when(cipher.getString(2)).thenReturn("TLS_AES_256_GCM_SHA384");
        when(statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")).thenReturn(cipher);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void rejectsWrongAccountSchemaUuidOrVersion(int column) throws Exception {
        when(identity.getString(column)).thenReturn("wrong");
        assertThatThrownBy(() -> D12DemoDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(D12DemoDatabaseGuard.Rejected.class);
    }

    @ParameterizedTest
    @EnumSource(value = SslMode.class, names = "VERIFY_IDENTITY", mode = EnumSource.Mode.EXCLUDE)
    void rejectsUnverifiedTlsBeforeSql(SslMode mode) throws Exception {
        tlsProperties(mode, false);
        assertThatThrownBy(() -> D12DemoDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(D12DemoDatabaseGuard.Rejected.class);
        verify(connection, never()).createStatement();
    }

    @Test
    void rejectsSystemTrustFallbackBeforeSql() throws Exception {
        tlsProperties(SslMode.VERIFY_IDENTITY, true);
        assertThatThrownBy(() -> D12DemoDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(D12DemoDatabaseGuard.Rejected.class);
        verify(connection, never()).createStatement();
    }

    @Test
    void acceptsOnlyTheFourReaderGrants() throws Exception {
        grantRows(false);
        D12DemoDatabaseGuard.verifyStartup(connection, EXPECTED);
    }

    @Test
    void rejectsAdditionalWritePrivileges() throws Exception {
        grantRows(true);
        assertThatThrownBy(() -> D12DemoDatabaseGuard.verifyStartup(connection, EXPECTED))
                .isInstanceOf(D12DemoDatabaseGuard.Rejected.class);
    }

    private void tlsProperties(SslMode mode, boolean systemFallback) {
        var options = new Properties();
        options.setProperty("sslMode", mode.name());
        options.setProperty("fallbackToSystemTrustStore", Boolean.toString(systemFallback));
        var properties = new JdbcPropertySetImpl();
        properties.initializeProperties(options);
        when(mysql.getPropertySet()).thenReturn(properties);
    }

    private void grantRows(boolean writePrivilege) throws Exception {
        var role = mock(ResultSet.class);
        when(role.next()).thenReturn(true, false);
        when(role.getString(1)).thenReturn("NONE");
        when(statement.executeQuery("SELECT CURRENT_ROLE()")).thenReturn(role);
        var grants = mock(ResultSet.class);
        when(grants.next()).thenReturn(true, true, true, true, true, writePrivilege, false);
        when(grants.getString(1)).thenReturn("GRANT USAGE ON *.*" + ACCOUNT,
                "GRANT SELECT ON `fixture_reader_db`.`users`" + ACCOUNT,
                "GRANT SELECT ON `fixture_reader_db`.`categories`" + ACCOUNT,
                "GRANT SELECT ON `fixture_reader_db`.`tickets`" + ACCOUNT,
                "GRANT SELECT ON `fixture_reader_db`.`status_history`" + ACCOUNT,
                "GRANT UPDATE ON `fixture_reader_db`.`tickets`" + ACCOUNT);
        when(statement.executeQuery("SHOW GRANTS FOR CURRENT_USER()")).thenReturn(grants);
    }
}
