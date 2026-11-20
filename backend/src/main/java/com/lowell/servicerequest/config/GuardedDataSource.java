package com.lowell.servicerequest.config;

import com.lowell.servicerequest.service.D12DemoDatabaseGuard;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.core.env.Environment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Set;

final class GuardedDataSource {
    private static final Set<PosixFilePermission> PRIVATE_FILE = Set.of(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);

    private GuardedDataSource() {
    }

    static HikariConfig configuration(DatabaseSettings settings) throws IOException {
        Path truststore = privateFile(settings.truststoreFile());
        if (!settings.truststoreSha256().equals(sha256(truststore))) {
            throw new BeanInitializationException("The database truststore does not match its pinned SHA-256.");
        }

        var config = new HikariConfig();
        config.setDriverClassName("com.mysql.cj.jdbc.Driver");
        config.setJdbcUrl(settings.jdbcUrl());
        config.setUsername(settings.identity().username());
        config.setPassword(readSecret(settings.passwordFile()));
        config.setConnectionTimeout(5000);
        config.addDataSourceProperty("sslMode", settings.sslMode());
        config.addDataSourceProperty("trustCertificateKeyStoreUrl", truststore.toUri().toString());
        config.addDataSourceProperty("trustCertificateKeyStoreType", "PKCS12");
        config.addDataSourceProperty("trustCertificateKeyStorePassword", readSecret(settings.truststorePasswordFile()));
        config.addDataSourceProperty("fallbackToSystemTrustStore", "false");
        config.addDataSourceProperty("autoReconnect", "false");
        config.addDataSourceProperty("readOnlyPropagatesToServer", "false");
        config.addDataSourceProperty("connectTimeout", "5000");
        config.addDataSourceProperty("socketTimeout", "5000");
        return config;
    }

    static HikariConfig writerConfiguration(DatabaseSettings settings) throws IOException {
        var config = configuration(settings);
        config.addDataSourceProperty("useLocalSessionState", "true");
        config.addDataSourceProperty("characterSetResults", "UTF-8");
        return config;
    }

    static HikariDataSource open(Environment environment, String profile, StartupCheck check, boolean readOnly) {
        D12DemoConfiguration.requireReadOnlyConfiguration(environment);
        return open(environment, profile, check, readOnly, false);
    }

    static HikariDataSource openWriter(Environment environment, String profile, StartupCheck check) {
        D12DemoConfiguration.requireReadOnlyConfiguration(environment);
        return open(environment, profile, check, false, true);
    }

    private static HikariDataSource open(Environment environment, String profile, StartupCheck check, boolean readOnly, boolean writer) {
        var settings = DatabaseSettings.bind(environment, profile);
        HikariDataSource pool = null;
        boolean verified = false;
        try {
            var config = writer ? writerConfiguration(settings) : configuration(settings);
            config.setReadOnly(readOnly);
            pool = new HikariDataSource(config);
            try (var connection = pool.getConnection()) {
                check.verify(connection, settings.identity());
            }
            verified = true;
            return pool;
        } catch (SQLException | IOException | RuntimeException failure) {
            throw new BeanInitializationException("Guarded database startup preflight failed.");
        } finally {
            if (!verified && pool != null) {
                pool.close();
            }
        }
    }

    static void verifyLegacy(Connection connection, DatabaseSettings.Identity expected) throws SQLException {
        D12DemoDatabaseGuard.requireVerifiedTls(connection);
        try (var statement = connection.createStatement()) {
            try (var rows = statement.executeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid")) {
                if (!rows.next() || !expected.account().equals(rows.getString(1))
                        || !expected.schema().equals(rows.getString(2))
                        || !expected.serverUuid().equals(rows.getString(3)) || rows.next()) {
                    throw new SQLException("Guarded database identity mismatch.");
                }
            }
            if (D12DemoDatabaseGuard.sessionStatus(statement, "Ssl_cipher").isBlank()) {
                throw new SQLException("Guarded database TLS cipher missing.");
            }
        }
    }

    @FunctionalInterface
    interface StartupCheck {
        void verify(Connection connection, DatabaseSettings.Identity expected) throws SQLException;
    }

    private static Path privateFile(Path supplied) throws IOException {
        Path path = supplied.normalize();
        if (!path.isAbsolute() || !path.equals(path.toRealPath())
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                || !Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS).equals(PRIVATE_FILE)
                || path.startsWith(Path.of("").toRealPath())) {
            throw new BeanInitializationException("Database material must be an external canonical 0600 file.");
        }
        return path;
    }

    private static String readSecret(Path supplied) throws IOException {
        String value = Files.readString(privateFile(supplied)).strip();
        if (value.isEmpty()) {
            throw new BeanInitializationException("A database password file is empty.");
        }
        return value;
    }

    private static String sha256(Path path) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                byte[] buffer = new byte[8192];
                for (int count; (count = input.read(buffer)) != -1;) {
                    digest.update(buffer, 0, count);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is unavailable.", failure);
        }
    }
}
