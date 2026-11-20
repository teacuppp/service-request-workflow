package com.lowell.servicerequest.service;

import com.lowell.servicerequest.config.DatabaseSettings;
import com.mysql.cj.conf.PropertyDefinitions.SslMode;
import com.mysql.cj.conf.PropertyKey;
import com.mysql.cj.jdbc.JdbcConnection;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.ConnectionReleaseMode;
import org.hibernate.engine.spi.SessionImplementor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

@Component
@Profile(D12DemoDatabaseGuard.PROFILE)
public class D12DemoDatabaseGuard implements DatabaseGuard {

    public static final String SETTINGS_PROFILE = "d12-demo";
    public static final String PROFILE = "d12-demo & !d6-local & !d10-local & !bootstrap";
    private static Set<String> readerGrants(DatabaseSettings.Identity expected) {
        String grantee = expected.grantee();
        String prefix = "GRANT SELECT ON `" + expected.schema() + "`.";
        return Set.of("GRANT USAGE ON *.*" + grantee,
                prefix + "`users`" + grantee,
                prefix + "`categories`" + grantee,
                prefix + "`tickets`" + grantee,
                prefix + "`status_history`" + grantee);
    }

    private final DatabaseSettings.Identity expected;

    @Autowired
    public D12DemoDatabaseGuard(Environment environment) {
        this(DatabaseSettings.bind(environment, SETTINGS_PROFILE).identity());
    }

    public D12DemoDatabaseGuard(DatabaseSettings.Identity expected) {
        this.expected = expected;
    }

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public void requireIsolatedDatabase() {
        try {
            verifyTransaction(entityManager, connection -> verifyIdentity(connection, expected));
        } catch (Rejected rejection) {
            throw rejection;
        } catch (SQLException | RuntimeException failure) {
            throw new Rejected("Could not verify the D12 transaction's database identity.");
        }
    }

    @FunctionalInterface
    interface ConnectionCheck {
        void verify(Connection connection) throws SQLException;
    }

    static void verifyTransaction(EntityManager entityManager, ConnectionCheck check) throws SQLException {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !(TransactionSynchronizationManager.getResource(entityManager.getEntityManagerFactory())
                instanceof EntityManagerHolder holder)
                || !holder.isSynchronizedWithTransaction() || !holder.getEntityManager().isJoinedToTransaction()) {
            throw new Rejected("D12 requires a joined transaction-bound connection.");
        }
        var session = holder.getEntityManager().unwrap(SessionImplementor.class);
        var logical = session.getJdbcCoordinator().getLogicalConnection();
        var release = logical.getConnectionHandlingMode().getReleaseMode();
        if (release != ConnectionReleaseMode.AFTER_TRANSACTION && release != ConnectionReleaseMode.ON_CLOSE) {
            throw new Rejected("D12 requires the same JDBC connection throughout the transaction.");
        }
        var connection = logical.getPhysicalConnection();
        check.verify(connection);
        if (!logical.isPhysicallyConnected() || logical.getPhysicalConnection() != connection) {
            throw new Rejected("D12 connection changed during verification.");
        }
    }

    public static void verifyStartup(Connection connection, DatabaseSettings.Identity expected) throws SQLException {
        verifyIdentity(connection, expected);
        try (var statement = connection.createStatement()) {
            try (var role = statement.executeQuery("SELECT CURRENT_ROLE()")) {
                if (!role.next() || !"NONE".equals(role.getString(1)) || role.next()) {
                    throw new Rejected("The D12 database reader has an active role.");
                }
            }
            var grants = new HashSet<String>();
            try (var rows = statement.executeQuery("SHOW GRANTS FOR CURRENT_USER()")) {
                while (rows.next()) {
                    grants.add(rows.getString(1));
                }
            }
            if (!readerGrants(expected).equals(grants)) {
                throw new Rejected("D12 database reader privileges do not match the approved grants.");
            }
        }
    }

    static void verifyIdentity(Connection connection, DatabaseSettings.Identity expected) throws SQLException {
        requireVerifiedTls(connection);
        try (var statement = connection.createStatement()) {
            try (var row = statement.executeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid, VERSION()")) {
                if (!row.next() || !expected.account().equals(row.getString(1)) || !expected.schema().equals(row.getString(2))
                        || !expected.serverUuid().equals(row.getString(3)) || !"8.2.0".equals(row.getString(4)) || row.next()) {
                    throw new Rejected("D12 connected database identity did not match the approved reader and instance.");
                }
            }
            String tlsVersion = sessionStatus(statement, "Ssl_version");
            if (!Set.of("TLSv1.2", "TLSv1.3").contains(tlsVersion) || sessionStatus(statement, "Ssl_cipher").isBlank()) {
                throw new Rejected("D12 TLS session status did not match the approved configuration.");
            }
        }
    }

    public static void requireVerifiedTls(Connection connection) throws SQLException {
        JdbcConnection mysql = connection.unwrap(JdbcConnection.class);
        if (mysql == null) {
            throw new Rejected("The connection does not expose Connector/J TLS status.");
        }
        var properties = mysql.getPropertySet();
        if (properties.<SslMode>getEnumProperty(PropertyKey.sslMode).getValue() != SslMode.VERIFY_IDENTITY
                || !Boolean.FALSE.equals(properties.getBooleanProperty(PropertyKey.fallbackToSystemTrustStore).getValue())
                || !mysql.getSession().isSSLEstablished()) {
            throw new Rejected("D12 requires verified TLS server identity and the private truststore.");
        }
    }

    public static String sessionStatus(Statement statement, String name) throws SQLException {
        try (var row = statement.executeQuery("SHOW SESSION STATUS LIKE '" + name + "'")) {
            if (!row.next()) {
                throw new Rejected("D12 TLS session status was missing.");
            }
            String value = row.getString(2);
            if (value == null || row.next()) {
                throw new Rejected("D12 TLS session status was invalid.");
            }
            return value;
        }
    }

    public static final class Rejected extends DatabaseGuard.Rejected {
        public Rejected(String message) {
            super(message);
        }
    }
}
