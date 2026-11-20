package com.lowell.servicerequest.service;

import com.lowell.servicerequest.config.DatabaseSettings;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.ConnectionReleaseMode;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.resource.jdbc.spi.LogicalConnectionImplementor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;

@Component
@Profile(D10DatabaseGuard.PROFILE)
public class D10DatabaseGuard implements DatabaseGuard {

    public static final String SETTINGS_PROFILE = "d10-local";
    public static final String PROFILE = "mysql & d10-local & !d6-local & !bootstrap";
    private final DatabaseSettings.Identity expected;

    @Autowired
    public D10DatabaseGuard(Environment environment) {
        this(DatabaseSettings.bind(environment, SETTINGS_PROFILE).identity());
    }

    public D10DatabaseGuard(DatabaseSettings.Identity expected) {
        this.expected = expected;
    }

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public void requireIsolatedDatabase() {
        try {
            if (!TransactionSynchronizationManager.isActualTransactionActive()
                    || !(TransactionSynchronizationManager.getResource(entityManager.getEntityManagerFactory())
                    instanceof EntityManagerHolder holder)
                    || !holder.isSynchronizedWithTransaction()
                    || !holder.getEntityManager().isJoinedToTransaction()) {
                throw new Rejected("No joined transaction-bound EntityManager for D10.");
            }

            var session = holder.getEntityManager().unwrap(SessionImplementor.class);
            LogicalConnectionImplementor logical = session.getJdbcCoordinator().getLogicalConnection();
            ConnectionReleaseMode release = logical.getConnectionHandlingMode().getReleaseMode();
            if (release != ConnectionReleaseMode.AFTER_TRANSACTION && release != ConnectionReleaseMode.ON_CLOSE) {
                throw new Rejected("Hibernate does not hold the D10 JDBC connection through the transaction.");
            }
            Connection connection = logical.getPhysicalConnection();
            verifyTarget(connection, expected);
            if (!logical.isPhysicallyConnected() || logical.getPhysicalConnection() != connection) {
                throw new Rejected("The JDBC connection changed during the D10 database check.");
            }
        } catch (Rejected rejected) {
            throw rejected;
        } catch (SQLException | RuntimeException failure) {
            throw new Rejected("Could not verify the transaction's D10 database connection.");
        }
    }

    static void verifyTarget(Connection connection, DatabaseSettings.Identity expected) throws SQLException {
        if (expected == null) {
            throw new Rejected("The expected D10 identity is missing.");
        }
        try {
            D12DemoDatabaseGuard.requireVerifiedTls(connection);
        } catch (D12DemoDatabaseGuard.Rejected failure) {
            throw new Rejected("D10 requires verified TLS and its private truststore.");
        }
        // Use the transaction's physical connection directly. No separate pool checkout or JPA auto-flush.
        try (var statement = connection.createStatement()) {
            try (ResultSet identity = statement.executeQuery("SELECT CURRENT_USER(), DATABASE(), @@server_uuid")) {
                if (!identity.next() || !expected.account().equals(identity.getString(1))
                        || !expected.schema().equals(identity.getString(2))
                        || !expected.serverUuid().equals(identity.getString(3)) || identity.next()) {
                    throw new Rejected("The connected identity did not match the D10 target.");
                }
            }
            try (ResultSet tls = statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")) {
                if (!tls.next()) {
                    throw new Rejected("The D10 TLS status is unavailable.");
                }
                String cipher = tls.getString(2);
                if (cipher == null || cipher.isBlank() || tls.next()) {
                    throw new Rejected("The D10 TLS status is invalid.");
                }
            }
        }
    }
}
