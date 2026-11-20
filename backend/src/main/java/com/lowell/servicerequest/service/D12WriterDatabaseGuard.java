package com.lowell.servicerequest.service;

import com.lowell.servicerequest.config.DatabaseSettings;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;

@Component
@Profile(D12WriterDatabaseGuard.PROFILE)
public class D12WriterDatabaseGuard implements DatabaseGuard {

    public static final String SETTINGS_PROFILE = "d12-4-writer";
    public static final String PROFILE = "d12-4-writer & !d12-demo & !d6-local & !d10-local & !bootstrap & !mysql";
    private static Set<String> approvedGrants(DatabaseSettings.Identity expected) {
        String grantee = expected.grantee();
        String prefix = " ON `" + expected.schema() + "`.";
        return Set.of(
                "GRANT USAGE ON *.*" + grantee,
                "GRANT SELECT (`created_at`, `id`, `password_hash`, `role`, `username`)" + prefix + "`users`" + grantee,
                "GRANT SELECT" + prefix + "`categories`" + grantee,
                "GRANT SELECT, INSERT, UPDATE (`status`)" + prefix + "`tickets`" + grantee,
                "GRANT SELECT, INSERT" + prefix + "`status_history`" + grantee);
    }

    private final DatabaseSettings.Identity expected;
    private final WriterRequestCorrelation correlation;

    @Autowired
    public D12WriterDatabaseGuard(WriterRequestCorrelation correlation, Environment environment) {
        this(correlation, DatabaseSettings.bind(environment, SETTINGS_PROFILE).identity());
    }

    public D12WriterDatabaseGuard(WriterRequestCorrelation correlation, DatabaseSettings.Identity expected) {
        this.expected = expected;
        this.correlation = correlation;
    }

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public void requireIsolatedDatabase() {
        try {
            D12DemoDatabaseGuard.verifyTransaction(entityManager, connection -> {
                verifyIdentity(connection, expected);
                correlation.bindVerified(connection, expected.serverUuid());
            });
        } catch (Rejected rejection) {
            throw rejection;
        } catch (SQLException | RuntimeException failure) {
            throw new Rejected("Could not verify the D12 Writer transaction connection.");
        }
    }

    public static void verifyStartup(Connection connection, DatabaseSettings.Identity expected) throws SQLException {
        verifyIdentity(connection, expected);
        try (var statement = connection.createStatement()) {
            try (var role = statement.executeQuery("SELECT CURRENT_ROLE()")) {
                if (!role.next() || !"NONE".equals(role.getString(1)) || role.next()) {
                    throw new Rejected("The D12 Writer account has an unexpected active role.");
                }
            }
            var grants = new HashSet<String>();
            try (var rows = statement.executeQuery("SHOW GRANTS FOR CURRENT_USER()")) {
                while (rows.next()) grants.add(rows.getString(1));
            }
            if (!approvedGrants(expected).equals(grants)) {
                throw new Rejected("D12 Writer grants differ from the approved baseline.");
            }
        }
    }

    static void verifyIdentity(Connection connection, DatabaseSettings.Identity expected) throws SQLException {
        D12DemoDatabaseGuard.requireVerifiedTls(connection);
        try (var statement = connection.createStatement()) {
            try (var row = statement.executeQuery(
                    "SELECT CURRENT_USER(), DATABASE(), @@server_uuid, VERSION(), @@GLOBAL.require_secure_transport")) {
                if (!row.next() || !expected.account().equals(row.getString(1)) || !expected.schema().equals(row.getString(2))
                        || !expected.serverUuid().equals(row.getString(3)) || !"8.2.0".equals(row.getString(4))
                        || !row.getBoolean(5) || row.next()) {
                    throw new Rejected("D12 Writer identity or secure transport did not match the approved instance.");
                }
            }
            String protocol = D12DemoDatabaseGuard.sessionStatus(statement, "Ssl_version");
            if (!Set.of("TLSv1.2", "TLSv1.3").contains(protocol)
                    || D12DemoDatabaseGuard.sessionStatus(statement, "Ssl_cipher").isBlank()) {
                throw new Rejected("D12 Writer TLS session did not match the approved configuration.");
            }
        }
    }

    public static final class Rejected extends DatabaseGuard.Rejected {
        public Rejected(String message) {
            super(message);
        }
    }
}
