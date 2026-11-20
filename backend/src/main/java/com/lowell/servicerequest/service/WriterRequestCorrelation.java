package com.lowell.servicerequest.service;

import com.mysql.cj.jdbc.JdbcConnection;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

@Component
@Profile(D12WriterDatabaseGuard.PROFILE)
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public final class WriterRequestCorrelation extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-ID";
    private static final Logger AUDIT = LoggerFactory.getLogger(WriterRequestCorrelation.class);
    private final UUID processId = UUID.randomUUID();
    private final ThreadLocal<UUID> requestId = new ThreadLocal<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (requestId.get() != null) {
            throw new ServletException("Unexpected nested Writer request context.");
        }
        UUID id = UUID.randomUUID();
        requestId.set(id);
        try {
            response.setHeader(REQUEST_ID_HEADER, id.toString());
            chain.doFilter(request, response);
        } finally {
            requestId.remove();
        }
    }

    void bindVerified(Connection connection, String serverUuid) throws SQLException {
        UUID activeRequest = requestId.get();
        if (activeRequest == null || !TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive() || !AUDIT.isInfoEnabled()) {
            throw new D12WriterDatabaseGuard.Rejected("Writer request or transaction evidence is unavailable.");
        }

        JdbcConnection physical = connection.unwrap(JdbcConnection.class);
        if (physical == null) {
            throw new D12WriterDatabaseGuard.Rejected("Writer physical connection identity is unavailable.");
        }
        long connectionId = physical.getId();
        if (connectionId <= 0 || connectionId > 0xffff_ffffL) {
            throw new D12WriterDatabaseGuard.Rejected("Writer physical connection identity is invalid.");
        }

        for (var sync : TransactionSynchronizationManager.getSynchronizations()) {
            if (sync instanceof Completion audit) {
                if (!audit.binding.requestId().equals(activeRequest) || audit.physical != physical
                        || audit.binding.connectionId() != connectionId || !audit.binding.serverUuid().equals(serverUuid)) {
                    throw new D12WriterDatabaseGuard.Rejected("Writer transaction connection evidence conflicts.");
                }
                return;
            }
        }

        var binding = new Binding(processId, activeRequest, UUID.randomUUID(), connectionId, serverUuid);
        TransactionSynchronizationManager.registerSynchronization(new Completion(binding, physical));
        binding.log("BIND", "PENDING");
    }

    private record Binding(UUID processId, UUID requestId, UUID transactionId, long connectionId, String serverUuid) {
        void log(String event, String state) {
            AUDIT.info("WRITER_CORRELATION_V1\t{}\t{}\t{}\t{}\t{}\t{}\t{}", event, processId, requestId,
                    transactionId, serverUuid, connectionId, state);
        }
    }

    private static final class Completion implements TransactionSynchronization {
        private final Binding binding;
        private final JdbcConnection physical;

        private Completion(Binding binding, JdbcConnection physical) {
            this.binding = binding;
            this.physical = physical;
        }

        @Override
        public void afterCompletion(int status) {
            String state = switch (status) {
                case STATUS_COMMITTED -> "COMMITTED";
                case STATUS_ROLLED_BACK -> "ROLLED_BACK";
                default -> "UNKNOWN";
            };
            binding.log("COMPLETE", state);
        }
    }
}
