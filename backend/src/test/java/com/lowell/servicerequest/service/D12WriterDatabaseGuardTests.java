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
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class D12WriterDatabaseGuardTests {
    private static final DatabaseSettings.Identity EXPECTED = new DatabaseSettings.Identity(
            "fixture_writer_db", "fixture_writer", "192.0.2.11", "20000000-0000-4000-8000-000000000012");
    // Synthetic rows using the MySQL 8.2.0 SHOW GRANTS format.
    private static final String WRITER = " TO `fixture_writer`@`192.0.2.11`";
    private static final String DEMO = " ON `fixture_writer_db`.";
    private static final String TICKET_GRANT = "GRANT SELECT, INSERT, UPDATE (`status`)" + DEMO + "`tickets`" + WRITER;
    private static final List<String> MYSQL_GRANTS = List.of(
            "GRANT USAGE ON *.*" + WRITER,
            "GRANT SELECT" + DEMO + "`categories`" + WRITER,
            "GRANT SELECT, INSERT" + DEMO + "`status_history`" + WRITER,
            TICKET_GRANT,
            "GRANT SELECT (`created_at`, `id`, `password_hash`, `role`, `username`)" + DEMO + "`users`" + WRITER);

    private final Connection connection = mock(Connection.class);
    private final JdbcConnection mysql = mock(JdbcConnection.class, RETURNS_DEEP_STUBS);
    private final Statement statement = mock(Statement.class);
    private final ResultSet identity = mock(ResultSet.class);

    @BeforeEach
    void configureDatabase() throws Exception {
        when(connection.unwrap(JdbcConnection.class)).thenReturn(mysql);
        tlsProperties(SslMode.VERIFY_IDENTITY, false);
        when(mysql.getSession().isSSLEstablished()).thenReturn(true);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid, VERSION(), @@GLOBAL.require_secure_transport"))
                .thenReturn(identity);
        when(identity.next()).thenReturn(true, false);
        when(identity.getString(1)).thenReturn("fixture_writer@192.0.2.11");
        when(identity.getString(2)).thenReturn("fixture_writer_db");
        when(identity.getString(3)).thenReturn("20000000-0000-4000-8000-000000000012");
        when(identity.getString(4)).thenReturn("8.2.0");
        when(identity.getBoolean(5)).thenReturn(true);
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
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
    }

    @ParameterizedTest
    @EnumSource(value = SslMode.class, names = "VERIFY_IDENTITY", mode = EnumSource.Mode.EXCLUDE)
    void rejectsUnverifiedTlsBeforeSql(SslMode mode) throws Exception {
        tlsProperties(mode, false);
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
        verify(connection, never()).createStatement();
    }

    @Test
    void rejectsSystemTrustFallbackBeforeSql() throws Exception {
        tlsProperties(SslMode.VERIFY_IDENTITY, true);
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
        verify(connection, never()).createStatement();
    }

    @Test
    void rejectsInsecureServerTransport() throws Exception {
        when(identity.getBoolean(5)).thenReturn(false);
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
    }

    @Test
    void acceptsTheObservedMysql82WriterGrants() throws Exception {
        grantRows("NONE", MYSQL_GRANTS);
        D12WriterDatabaseGuard.verifyStartup(connection, EXPECTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "GRANT SELECT, INSERT",
            "GRANT SELECT, INSERT, UPDATE (`description`)",
            "GRANT SELECT, INSERT, UPDATE (`description`, `status`)",
            "GRANT SELECT, INSERT, UPDATE"
    })
    void rejectsMissingStatusOrWrongTicketUpdateScope(String privileges) throws Exception {
        var rows = new ArrayList<>(MYSQL_GRANTS);
        rows.set(rows.indexOf(TICKET_GRANT), privileges + DEMO + "`tickets`" + WRITER);
        grantRows("NONE", rows);
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyStartup(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "GRANT UPDATE ON *.*",
            "GRANT UPDATE ON `fixture_writer_db`.*",
            "GRANT UPDATE ON `fixture_writer_db`.`tickets`",
            "GRANT `unexpected_role`@`%`",
            "GRANT PROXY ON `root`@`localhost`",
            "UNRECOGNIZED PRIVILEGE REPRESENTATION"
    })
    void rejectsExtraGrants(String privilege) throws Exception {
        var rows = new ArrayList<>(MYSQL_GRANTS);
        rows.add(privilege + WRITER);
        grantRows("NONE", rows);
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyStartup(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
    }

    @Test
    void rejectsGrantOptionOnOtherwiseApprovedTicketGrant() throws Exception {
        var rows = new ArrayList<>(MYSQL_GRANTS);
        rows.set(rows.indexOf(TICKET_GRANT), TICKET_GRANT + " WITH GRANT OPTION");
        grantRows("NONE", rows);
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyStartup(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
    }

    @Test
    void rejectsActiveRoleBeforeCheckingGrants() throws Exception {
        var role = mock(ResultSet.class);
        when(role.next()).thenReturn(true, false);
        when(role.getString(1)).thenReturn("`unexpected_role`@`%`");
        when(statement.executeQuery("SELECT CURRENT_ROLE()")).thenReturn(role);
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyStartup(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
        verify(statement, never()).executeQuery("SHOW GRANTS FOR CURRENT_USER()");
    }

    @Test
    void rejectsWriterNameWithAnUnapprovedHost() throws Exception {
        when(identity.getString(1)).thenReturn("fixture_writer@192.0.2.12");
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
    }

    @Test
    void rejectsAbsentTlsSessionBeforeSql() throws Exception {
        when(mysql.getSession().isSSLEstablished()).thenReturn(false);
        assertThatThrownBy(() -> D12WriterDatabaseGuard.verifyIdentity(connection, EXPECTED))
                .isInstanceOf(DatabaseGuard.Rejected.class);
        verify(connection, never()).createStatement();
    }

    private void tlsProperties(SslMode mode, boolean systemFallback) {
        var options = new Properties();
        options.setProperty("sslMode", mode.name());
        options.setProperty("fallbackToSystemTrustStore", Boolean.toString(systemFallback));
        var properties = new JdbcPropertySetImpl();
        properties.initializeProperties(options);
        when(mysql.getPropertySet()).thenReturn(properties);
    }

    private void grantRows(String currentRole, List<String> sentences) throws Exception {
        var role = mock(ResultSet.class);
        when(role.next()).thenReturn(true, false);
        when(role.getString(1)).thenReturn(currentRole);
        when(statement.executeQuery("SELECT CURRENT_ROLE()")).thenReturn(role);

        var grants = mock(ResultSet.class);
        var iterator = sentences.iterator();
        when(grants.next()).thenAnswer(call -> iterator.hasNext());
        when(grants.getString(1)).thenAnswer(call -> iterator.next());
        when(statement.executeQuery("SHOW GRANTS FOR CURRENT_USER()")).thenReturn(grants);
    }
}
