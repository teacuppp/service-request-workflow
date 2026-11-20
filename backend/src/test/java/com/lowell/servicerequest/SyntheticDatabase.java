package com.lowell.servicerequest;

import com.mysql.cj.Session;
import com.mysql.cj.conf.PropertyDefinitions.SslMode;
import com.mysql.cj.conf.PropertyKey;
import com.mysql.cj.conf.RuntimeProperty;
import com.mysql.cj.jdbc.JdbcConnection;
import com.mysql.cj.jdbc.JdbcPropertySet;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.mockito.MockedConstruction;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

final class SyntheticDatabase {
    static final String URL = "jdbc:mysql://127.0.0.1:33444/fixture_db";
    static final String USER = "fixture_user";
    static final String UUID = "10000000-0000-4000-8000-000000000015";
    static final String PREFIX = "workflow.database.d6-local.";

    private SyntheticDatabase() {}

    static Map<String, String> properties(Path directory) throws Exception {
        return properties(directory, "d6-local");
    }

    static Map<String, String> properties(Path directory, String profile) throws Exception {
        String prefix = "workflow.database." + profile + ".";
        var truststore = privateFile(directory.resolve("fixture.p12"), "synthetic truststore bytes");
        var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(truststore)));
        var settings = new LinkedHashMap<String, String>();
        settings.put(prefix + "jdbc-url", URL);
        settings.put(prefix + "identity.schema", "fixture_db");
        settings.put(prefix + "identity.username", USER);
        settings.put(prefix + "identity.account-host", "192.0.2.15");
        settings.put(prefix + "identity.server-uuid", UUID);
        settings.put(prefix + "ssl-mode", "VERIFY_IDENTITY");
        settings.put(prefix + "truststore-file", truststore.toString());
        settings.put(prefix + "truststore-sha256", digest);
        settings.put(prefix + "truststore-password-file",
                privateFile(directory.resolve("store-password"), "fixture-store-secret").toString());
        settings.put(prefix + "password-file", privateFile(directory.resolve("password"), "fixture-password").toString());
        settings.put("spring.jpa.hibernate.ddl-auto", "none");
        settings.put("spring.jpa.generate-ddl", "false");
        settings.put("spring.sql.init.mode", "never");
        settings.put("spring.flyway.enabled", "false");
        settings.put("spring.liquibase.enabled", "false");
        return settings;
    }

    private static Path privateFile(Path path, String contents) throws Exception {
        Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        Files.writeString(path, contents);
        return path.toRealPath();
    }

    static String[] arguments(Map<String, String> settings) {
        return settings.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toArray(String[]::new);
    }

    static MockedConstruction<HikariDataSource> pool(AtomicReference<HikariConfig> captured, Connection connection) {
        return mockConstruction(HikariDataSource.class, (pool, context) -> {
            captured.set((HikariConfig) context.arguments().getFirst());
            when(pool.getConnection()).thenReturn(connection);
        });
    }

    @SuppressWarnings("unchecked")
    static Connection connection(String account, String schema, String uuid, boolean tls) throws Exception {
        var connection = mock(Connection.class);
        var mysql = mock(JdbcConnection.class);
        var properties = mock(JdbcPropertySet.class);
        RuntimeProperty<SslMode> sslMode = mock(RuntimeProperty.class);
        RuntimeProperty<Boolean> fallback = mock(RuntimeProperty.class);
        var session = mock(Session.class);
        var statement = mock(Statement.class);
        var identity = mock(ResultSet.class);
        var cipher = mock(ResultSet.class);

        when(connection.unwrap(JdbcConnection.class)).thenReturn(mysql);
        when(mysql.getPropertySet()).thenReturn(properties);
        when(mysql.getSession()).thenReturn(session);
        when(properties.<SslMode>getEnumProperty(PropertyKey.sslMode)).thenReturn(sslMode);
        when(sslMode.getValue()).thenReturn(SslMode.VERIFY_IDENTITY);
        when(properties.getBooleanProperty(PropertyKey.fallbackToSystemTrustStore)).thenReturn(fallback);
        when(fallback.getValue()).thenReturn(false);
        when(session.isSSLEstablished()).thenReturn(tls);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid")).thenReturn(identity);
        when(identity.next()).thenReturn(true, false);
        when(identity.getString(1)).thenReturn(account);
        when(identity.getString(2)).thenReturn(schema);
        when(identity.getString(3)).thenReturn(uuid);
        when(statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")).thenReturn(cipher);
        when(cipher.next()).thenReturn(true, false);
        when(cipher.getString(2)).thenReturn("fixture-cipher");
        return connection;
    }
}
