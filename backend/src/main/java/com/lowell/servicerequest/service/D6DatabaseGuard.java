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
import java.sql.SQLException;

@Component
@Profile(D6DatabaseGuard.PROFILE)
public class D6DatabaseGuard implements DatabaseGuard {

    public static final String SETTINGS_PROFILE = "d6-local";
    public static final String PROFILE = "mysql & d6-local & !d10-local & !bootstrap";
    private final DatabaseSettings.Identity expected;

    @Autowired
    public D6DatabaseGuard(Environment environment) {
        this(DatabaseSettings.bind(environment, SETTINGS_PROFILE).identity());
    }

    public D6DatabaseGuard(DatabaseSettings.Identity expected) {
        this.expected = expected;
    }

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public void requireIsolatedDatabase() {
        try {
            EntityManager transactionEntityManager = currentTransactionEntityManager();
            SessionImplementor session = transactionEntityManager.unwrap(SessionImplementor.class);
            LogicalConnectionImplementor logical = session.getJdbcCoordinator().getLogicalConnection();
            ConnectionReleaseMode release = logical.getConnectionHandlingMode().getReleaseMode();
            if (release != ConnectionReleaseMode.AFTER_TRANSACTION && release != ConnectionReleaseMode.ON_CLOSE) {
                throw new Rejected("Hibernate does not hold the JDBC connection through the transaction.");
            }

            Connection connection = logical.getPhysicalConnection();
            D12DemoDatabaseGuard.requireVerifiedTls(connection);

            Object result = transactionEntityManager.createNativeQuery(
                    "SELECT CURRENT_USER(), DATABASE(), @@server_uuid").getSingleResult();
            if (!(result instanceof Object[] identity) || identity.length != 3
                    || !expected.account().equals(identity[0]) || !expected.schema().equals(identity[1])
                    || !expected.serverUuid().equals(identity[2])) {
                throw new Rejected("The connected account or database did not match the D6 target.");
            }
            if (!logical.isPhysicallyConnected() || logical.getPhysicalConnection() != connection) {
                throw new Rejected("The JDBC connection changed during the D6 database check.");
            }
        } catch (D12DemoDatabaseGuard.Rejected failure) {
            throw new Rejected("The D6 transaction requires verified TLS and its private truststore.");
        } catch (Rejected rejected) {
            throw rejected;
        } catch (SQLException | RuntimeException failure) {
            throw new Rejected("Could not verify the transaction's D6 database connection.");
        }
    }

    private EntityManager currentTransactionEntityManager() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !(TransactionSynchronizationManager.getResource(entityManager.getEntityManagerFactory())
                instanceof EntityManagerHolder holder)
                || !holder.isSynchronizedWithTransaction()
                || !holder.getEntityManager().isJoinedToTransaction()) {
            throw new Rejected("No joined transaction-bound EntityManager for D6.");
        }
        return holder.getEntityManager();
    }

    public static final class Rejected extends DatabaseGuard.Rejected {
        public Rejected(String message) {
            super(message);
        }
    }
}
