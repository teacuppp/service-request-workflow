package com.lowell.servicerequest.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mysql.cj.jdbc.JdbcConnection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WriterRequestCorrelationTests {
    private static final String SERVER_UUID = "20000000-0000-4000-8000-000000000012";
    private final WriterRequestCorrelation filter = new WriterRequestCorrelation();
    private final Logger logger = (Logger) LoggerFactory.getLogger(WriterRequestCorrelation.class);
    private final ListAppender<ILoggingEvent> events = new ListAppender<>();

    @BeforeEach void capture() {
        events.start();
        logger.addAppender(events);
    }

    @AfterEach void detach() {
        logger.detachAppender(events);
        events.stop();
    }

    @Test
    void servletDispatchUsesServerIdAndClearsContext() throws Exception {
        var jdbc = connection(41);
        var mvc = MockMvcBuilders.standaloneSetup(new Endpoint(() -> inTransaction(
                        () -> filter.bindVerified(jdbc, SERVER_UUID), TransactionSynchronization.STATUS_COMMITTED)))
                .addFilters(filter).build();
        var header = mvc.perform(get("/fixture").header("X-Request-ID", "client-id"))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader("X-Request-ID");
        assertNotNull(UUID.fromString(header));
        assertPair(records(), header, "41", "COMMITTED");
        inTransaction(() -> assertThrows(D12WriterDatabaseGuard.Rejected.class, () -> filter.bindVerified(jdbc, SERVER_UUID)),
                TransactionSynchronization.STATUS_ROLLED_BACK);
        assertEquals(2, records().size());
    }

    @Test
    void twoConcurrentRequestsGetSeparateBindingsAndReuseDoesNotRewriteEvidence() throws Exception {
        var one = connection(51);
        var two = connection(52);
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> concurrentRequest(one, barrier));
            var b = executor.submit(() -> concurrentRequest(two, barrier));
            var idA = a.get(6, TimeUnit.SECONDS);
            var idB = b.get(6, TimeUnit.SECONDS);
            var idC = request(() -> inTransaction(() -> filter.bindVerified(one, SERVER_UUID),
                    TransactionSynchronization.STATUS_ROLLED_BACK));
            assertNotEquals(idA, idB);
            assertNotEquals(idA, idC);
            var captured = records();
            assertPair(forRequest(captured, idA), idA, "51", "COMMITTED");
            assertPair(forRequest(captured, idB), idB, "52", "COMMITTED");
            assertPair(forRequest(captured, idC), idC, "51", "ROLLED_BACK");
            assertEquals(3, captured.stream().filter(r -> r[1].equals("BIND")).map(r -> r[4]).distinct().count());
        }
    }

    @Test
    void sameTransactionRecordsAtMostOneBindingAndRejectsConnectionChange() throws Exception {
        var first = connection(66);
        var replacement = connection(66);
        String rid = request(() -> inTransaction(() -> {
            filter.bindVerified(first, SERVER_UUID);
            filter.bindVerified(first, SERVER_UUID);
            assertThrows(D12WriterDatabaseGuard.Rejected.class, () -> filter.bindVerified(replacement, SERVER_UUID));
        }, TransactionSynchronization.STATUS_ROLLED_BACK));
        assertPair(records(), rid, "66", "ROLLED_BACK");
    }

    @Test
    void missingPhysicalIdentityDoesNotPublishEvidence() throws Exception {
        var absent = mock(Connection.class);
        var broken = mock(Connection.class);
        when(broken.unwrap(JdbcConnection.class)).thenThrow(new SQLException("fixture unwrap failure"));
        request(() -> inTransaction(() -> {
            assertThrows(D12WriterDatabaseGuard.Rejected.class, () -> filter.bindVerified(absent, SERVER_UUID));
            assertThrows(SQLException.class, () -> filter.bindVerified(broken, SERVER_UUID));
            assertThrows(D12WriterDatabaseGuard.Rejected.class, () -> filter.bindVerified(connection(0), SERVER_UUID));
        }, TransactionSynchronization.STATUS_ROLLED_BACK));
        assertTrue(records().isEmpty());
    }

    @Test
    void exceptionClearsRequestContextAndUnknownCompletionStaysUnknown() throws Exception {
        var jdbc = connection(77);
        assertThrows(IOException.class, () -> request(() -> { throw new IOException("fixture request abort"); }));
        inTransaction(() -> assertThrows(D12WriterDatabaseGuard.Rejected.class,
                () -> filter.bindVerified(jdbc, SERVER_UUID)), TransactionSynchronization.STATUS_ROLLED_BACK);
        String id = request(() -> inTransaction(() -> filter.bindVerified(jdbc, SERVER_UUID),
                TransactionSynchronization.STATUS_UNKNOWN));
        assertPair(records(), id, "77", "UNKNOWN");
    }

    private String concurrentRequest(Connection jdbc, CyclicBarrier barrier) throws Exception {
        return request(() -> inTransaction(() -> {
            filter.bindVerified(jdbc, SERVER_UUID);
            barrier.await(3, TimeUnit.SECONDS);
        }, TransactionSynchronization.STATUS_COMMITTED));
    }

    private String request(Checked work) throws Exception {
        var request = new MockHttpServletRequest("GET", "/fixture");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            try {
                work.run();
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new jakarta.servlet.ServletException(e);
            }
        });
        return response.getHeader("X-Request-ID");
    }

    private static Connection connection(long id) throws SQLException {
        var exposed = mock(Connection.class);
        var physical = mock(JdbcConnection.class);
        when(exposed.unwrap(JdbcConnection.class)).thenReturn(physical);
        when(physical.getId()).thenReturn(id);
        return exposed;
    }

    private static void inTransaction(Checked work, int status) throws Exception {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            work.run();
        } finally {
            var hooks = TransactionSynchronizationManager.getSynchronizations();
            TransactionSynchronizationManager.clear();
            for (var hook : hooks) {
                hook.afterCompletion(status);
            }
        }
    }

    private List<String[]> records() {
        return events.list.stream().map(e -> e.getFormattedMessage().split("\t")).toList();
    }

    private static List<String[]> forRequest(List<String[]> rows, String id) {
        return rows.stream().filter(row -> row[3].equals(id)).toList();
    }

    private static void assertPair(List<String[]> rows, String id, String cid, String terminal) {
        assertEquals(2, rows.size());
        var begin = rows.getFirst();
        var end = rows.getLast();
        assertEquals("BIND", begin[1]);
        assertEquals("COMPLETE", end[1]);
        assertEquals(id, begin[3]);
        assertEquals(cid, begin[6]);
        assertEquals("PENDING", begin[7]);
        assertEquals(terminal, end[7]);
        for (int i = 2; i <= 6; i++) {
            assertEquals(begin[i], end[i]);
        }
    }

    @FunctionalInterface interface Checked { void run() throws Exception; }

    @RestController
    static class Endpoint {
        private final Checked action;
        Endpoint(Checked action) { this.action = action; }
        @GetMapping("/fixture") String get() throws Exception {
            action.run();
            return "fixture";
        }
    }
}
