package com.lowell.servicerequest.config;

import com.lowell.servicerequest.dto.UpdateTicketStatusRequest;
import com.lowell.servicerequest.entity.Ticket;
import com.lowell.servicerequest.repository.CategoryRepository;
import com.lowell.servicerequest.repository.StatusHistoryRepository;
import com.lowell.servicerequest.repository.TicketRepository;
import com.lowell.servicerequest.security.ApplicationPrincipal;
import com.lowell.servicerequest.security.CurrentActorProvider;
import com.lowell.servicerequest.service.D12WriterDatabaseGuard;
import com.lowell.servicerequest.service.TicketService;
import com.lowell.servicerequest.service.WriterRequestCorrelation;
import com.mysql.cj.conf.PropertyKey;
import com.mysql.cj.conf.PropertySet;
import com.mysql.cj.jdbc.JdbcConnection;
import com.mysql.cj.protocol.StandardSocketFactory;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "DAY5_FIXTURE_MODE", matches = "normal|concurrent|grants|unknown")
class CandidateWireIT {
    private static final String TEXT = "维修工单 😀 𠮷";
    private static final String MODE = System.getenv("DAY5_FIXTURE_MODE");
    private static final int FIRST_DYNAMIC_PORT = 49152;
    private static int fixturePort;

    public static final class FixtureSocket extends StandardSocketFactory {
        @Override
        public <T extends Closeable> T connect(String host, int port, PropertySet properties, int timeout)
                throws IOException {
            if (!"127.0.0.1".equals(host) || port != fixturePort || port < FIRST_DYNAMIC_PORT) {
                throw new IOException("Connection outside the isolated fixture endpoint");
            }
            return super.connect(host, port, properties, timeout);
        }
    }

    @Test
    void exercisesCandidateUsingSyntheticPeer() throws Exception {
        assertTrue(Set.of("normal", "concurrent", "grants", "unknown").contains(MODE));
        fixturePort = Integer.parseInt(System.getenv("DAY5_FIXTURE_PORT"));
        assertTrue(fixturePort >= FIRST_DYNAMIC_PORT && fixturePort <= 65535);
        var settings = DatabaseSettings.bind(new org.springframework.core.env.StandardEnvironment(), "d12-4-writer");
        var expected = settings.identity();
        assertEquals("jdbc:mysql://127.0.0.1:" + fixturePort + "/synthetic", settings.jdbcUrl());
        assertEquals("fixture_user", expected.username());
        var cfg = GuardedDataSource.writerConfiguration(settings);
        assertEquals("true", cfg.getDataSourceProperties().getProperty("useLocalSessionState"));
        assertEquals("UTF-8", cfg.getDataSourceProperties().getProperty("characterSetResults"));
        assertFalse(cfg.getDataSourceProperties().containsKey("elideSetAutoCommits"));
        cfg.addDataSourceProperty("socketFactory", FixtureSocket.class.getName());
        cfg.setMinimumIdle(0);
        cfg.setMaximumPoolSize(Set.of("normal", "concurrent").contains(MODE) ? 2 : 1);
        cfg.setInitializationFailTimeout(-1);
        try (var pool = new HikariDataSource(cfg)) {
            try (var first = pool.getConnection()) {
                if ("grants".equals(MODE)) {
                    var failure = assertThrows(D12WriterDatabaseGuard.Rejected.class,
                            () -> D12WriterDatabaseGuard.verifyStartup(first, expected));
                    assertTrue(failure.getMessage().contains("grants"));
                    System.out.println("GUARD_REJECTED_GRANT_DRIFT");
                    return;
                }
                D12WriterDatabaseGuard.verifyStartup(first, expected);
                if ("unknown".equals(MODE)) {
                    try (var s = first.createStatement()) {
                        var failure = assertThrows(SQLException.class, () -> s.executeQuery("SELECT 2"));
                        assertEquals("42000", failure.getSQLState());
                        System.out.println("PEER_REJECTED_UNKNOWN_COMMAND");
                    }
                    return;
                }
                try (var second = pool.getConnection()) {
                    assertNotEquals(id(first), id(second));
                    assertEquals(2, pool.getHikariPoolMXBean().getActiveConnections());
                    D12WriterDatabaseGuard.verifyStartup(second, expected);
                    inspect(first);
                    inspect(second);
                    System.out.printf("SIMULTANEOUS\t%d\t%d%n", id(first), id(second));
                }
                try (var context = new AnnotationConfigApplicationContext()) {
                    context.registerBean(javax.sql.DataSource.class, () -> pool, d -> d.setDestroyMethodName(""));
                    context.register(Jpa.class);
                    context.refresh();
                    if ("concurrent".equals(MODE)) {
                        first.close();
                        var barrier = new CyclicBarrier(2);
                        try (var workers = Executors.newFixedThreadPool(2)) {
                            var left = workers.submit(() -> runRequest(context, false, barrier, 1));
                            var right = workers.submit(() -> runRequest(context, false, barrier, 2));
                            long firstId = left.get(15, TimeUnit.SECONDS);
                            long secondId = right.get(15, TimeUnit.SECONDS);
                            assertNotEquals(firstId, secondId);
                            System.out.printf("CONCURRENT_REQUESTS\t%d\t%d%n", firstId, secondId);
                        }
                        assertEquals(0, pool.getHikariPoolMXBean().getActiveConnections());
                        return;
                    }
                    runRequest(context, false, null, 1);
                    runRequest(context, true, null, 2);
                }
                assertEquals(1, pool.getHikariPoolMXBean().getActiveConnections());
            }
            assertEquals(0, pool.getHikariPoolMXBean().getActiveConnections());
            try (var again = pool.getConnection()) {
                assertTrue(again.getAutoCommit());
                System.out.printf("CLEAN_CHECKOUT\t%d%n", id(again));
                again.setAutoCommit(false);
                try (var stmt = again.createStatement(); var rows = stmt.executeQuery("SELECT 1")) {
                    assertTrue(rows.next() && rows.getInt(1) == 1);
                }
                System.out.printf("DIRTY_RETURN\t%d%n", id(again));
            }
            try (var again = pool.getConnection()) {
                assertTrue(again.getAutoCommit());
                System.out.printf("AFTER_DIRTY_RETURN\t%d%n", id(again));
            }
        }
    }

    private static long id(Connection connection) throws SQLException {
        return connection.unwrap(JdbcConnection.class).getId();
    }

    private static void inspect(Connection connection) throws SQLException {
        var driver = connection.unwrap(JdbcConnection.class);
        var properties = driver.getPropertySet();
        assertTrue(properties.getBooleanProperty(PropertyKey.useLocalSessionState).getValue());
        assertEquals("UTF-8", properties.getStringProperty(PropertyKey.characterSetResults).getValue());
        assertFalse(properties.getBooleanProperty(PropertyKey.elideSetAutoCommits).getValue());
        assertEquals("VERIFY_IDENTITY", properties.getEnumProperty(PropertyKey.sslMode).getValue().toString());
        assertFalse(properties.getBooleanProperty(PropertyKey.fallbackToSystemTrustStore).getValue());
        assertFalse(properties.getBooleanProperty(PropertyKey.autoReconnect).getValue());
        var session = driver.getSession().getServerSession();
        assertEquals("utf8mb4", session.getServerVariable("character_set_client"));
        assertEquals("utf8mb4", session.getServerVariable("character_set_connection"));
        assertEquals("utf8mb4_0900_ai_ci", session.getServerVariable("collation_connection"));
        assertEquals("utf8mb4", session.getServerVariable("character_set_results"));
        System.out.printf("PROPERTIES\t%d\ttrue\tUTF-8\tfalse\tVERIFY_IDENTITY\tfalse\tfalse%n", id(connection));
        System.out.printf("CHARSET\t%d\t%s\t%s\t%s\t%s%n", id(connection),
                session.getServerVariable("character_set_client"), session.getServerVariable("character_set_connection"),
                session.getServerVariable("collation_connection"), session.getServerVariable("character_set_results"));
        try (var stmt = connection.createStatement();
             var row = stmt.executeQuery("SELECT '" + TEXT + "' AS fixture_text")) {
            assertTrue(row.next());
            assertEquals(TEXT, row.getString(1));
            assertFalse(row.next());
            System.out.printf("ROUNDTRIP\t%d\t%s%n", id(connection), TEXT);
        }
    }

    private static long runRequest(AnnotationConfigApplicationContext context, boolean rollback,
                                   CyclicBarrier barrier, int reportNumber) throws Exception {
        var request = new MockHttpServletRequest("GET", "/fixture/request-context");
        request.addHeader(WriterRequestCorrelation.REQUEST_ID_HEADER, "untrusted-client-value");
        var response = new MockHttpServletResponse();
        var physical = new AtomicLong();
        context.getBean(WriterRequestCorrelation.class).doFilter(request, response, (req, res) -> {
            String requestId = response.getHeader(WriterRequestCorrelation.REQUEST_ID_HEADER);
            assertNotEquals("untrusted-client-value", requestId);
            var authorities = List.of(new SimpleGrantedAuthority(ApplicationPrincipal.ROLE_ADMINISTRATOR));
            var principal = new ApplicationPrincipal(3L, "fixture-admin", null, authorities);
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities));
            try {
                var emf = context.getBean(EntityManagerFactory.class);
                var tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
                Runnable execute = () -> tx.executeWithoutResult(status -> {
                    var em = EntityManagerFactoryUtils.getTransactionalEntityManager(emf);
                    assertNotNull(em);
                    long before = em.unwrap(Session.class).doReturningWork(CandidateWireIT::id);
                    physical.set(before);
                    if (barrier != null) {
                        try {
                            barrier.await(4, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException("Interrupted before concurrent fixture transaction", e);
                        } catch (java.util.concurrent.BrokenBarrierException | java.util.concurrent.TimeoutException e) {
                            throw new IllegalStateException("Second physical borrow did not overlap", e);
                        }
                    }
                    System.out.printf("REQUEST_BINDING\t%s\t%d\t%s%n",
                            requestId, before, rollback ? "ROLLED BACK" : "COMMITTED");
                    context.getBean(TicketService.class).updateStatus(10L, new UpdateTicketStatusRequest("In Progress"));
                    assertEquals(before, em.unwrap(Session.class).doReturningWork(CandidateWireIT::id));
                });
                if (rollback) {
                    var error = assertThrows(RuntimeException.class, execute::run);
                    Throwable cause = error;
                    while (cause != null && !(cause instanceof SQLException sql && sql.getErrorCode() == 60021)) {
                        cause = cause.getCause();
                    }
                    assertNotNull(cause, "Expected the original synthetic history rejection");
                    System.out.println("SYNTHETIC_HISTORY_REJECTED\t60021");
                } else {
                    execute.run();
                }
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        persistFixtureEvidence(response.getHeader(WriterRequestCorrelation.REQUEST_ID_HEADER),
                physical.get(), rollback ? 2 : 1, reportNumber);
        return physical.get();
    }

    private static void persistFixtureEvidence(String requestId, long physical, int ordinal, int reportNumber) throws Exception {
        Path wire = Path.of(System.getenv("DAY5_FIXTURE_WIRE"));
        Path evidence = wire.resolveSibling("request-" + reportNumber + ".pfs.json");
        var observer = new ProcessBuilder(System.getenv("DAY5_FIXTURE_PYTHON"),
                "-s", "-B", System.getenv("DAY5_FIXTURE_CORRELATION"), wire.toString(), evidence.toString(),
                requestId, Long.toString(physical), Integer.toString(ordinal)).inheritIO();
        observer.environment().clear();
        var process = observer.start();
        try {
            assertTrue(process.waitFor(8, TimeUnit.SECONDS), "Fixture collector deadline exceeded");
            assertEquals(0, process.exitValue());
            assertTrue(Files.size(evidence) > 0);
            System.out.printf("PFS_FIXTURE_PERSISTED\t%s\t%d%n", requestId, physical);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                assertTrue(process.waitFor(3, TimeUnit.SECONDS), "Fixture collector did not exit");
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableJpaRepositories(basePackageClasses = TicketRepository.class)
    @EnableTransactionManagement
    static class Jpa {
        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(javax.sql.DataSource pool) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(pool);
            factory.setPackagesToScan(Ticket.class.getPackageName());
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of(
                    "hibernate.dialect", "org.hibernate.dialect.MySQLDialect",
                    "hibernate.boot.allow_jdbc_metadata_access", "false",
                    "hibernate.hbm2ddl.auto", "none",
                    "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
            return factory;
        }
        @Bean
        JpaTransactionManager transactionManager(EntityManagerFactory emf) {
            return new JpaTransactionManager(emf);
        }
        @Bean
        WriterRequestCorrelation correlation() { return new WriterRequestCorrelation(); }

        @Bean
        D12WriterDatabaseGuard guard(WriterRequestCorrelation correlation,
                                     org.springframework.core.env.Environment environment) {
            return new D12WriterDatabaseGuard(correlation, environment);
        }

        @Bean(destroyMethod = "close")
        ValidatorFactory validatorFactory() { return Validation.buildDefaultValidatorFactory(); }

        @Bean
        TicketService ticketService(TicketRepository tickets, CategoryRepository categories, ValidatorFactory validators,
                                    D12WriterDatabaseGuard guard, StatusHistoryRepository history) {
            return new TicketService(tickets, categories, new CurrentActorProvider(), validators.getValidator(),
                    guard, history, Clock.fixed(Instant.parse("2026-01-01T13:00:00Z"), ZoneOffset.UTC));
        }
    }
}
