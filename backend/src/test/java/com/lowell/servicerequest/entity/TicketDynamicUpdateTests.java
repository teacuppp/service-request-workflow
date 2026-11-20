package com.lowell.servicerequest.entity;

import com.lowell.servicerequest.repository.TicketRepository;
import jakarta.persistence.LockModeType;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

class TicketDynamicUpdateTests {
    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 1, 1, 12, 0);
    private static final Map<String, Object> FIXTURE = Map.of(
            "id", 10L, "category_id", 11L, "created_by", 12L, "created_at", Timestamp.valueOf(CREATED),
            "description", "Original synthetic description", "status", "New", "title", "Synthetic ticket");

    private record Event(String kind, String sql) {}
    private final List<Event> inspected = new ArrayList<>();
    private final List<Event> intercepted = new ArrayList<>();
    private int localCommits;
    private int acquiredConnections;

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (obj, method, args) -> switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(obj);
                    case "equals" -> obj == args[0];
                    case "toString" -> "Synthetic JDBC " + type.getSimpleName();
                    default -> handler.invoke(obj, method, args);
                }));
    }

    private static UnsupportedOperationException unsupported(String type, String method) {
        return new UnsupportedOperationException(type + "." + method);
    }

    private final class SyntheticJdbc implements ConnectionProvider {
        @Override
        public Connection getConnection() {
            acquiredConnections++;
            boolean[] autoCommit = {true};
            return proxy(Connection.class, (p, method, args) -> switch (method.getName()) {
                case "prepareStatement" -> statement((Connection) p, (String) args[0]);
                case "getAutoCommit" -> autoCommit[0];
                case "setAutoCommit" -> { autoCommit[0] = (boolean) args[0]; yield null; }
                case "commit" -> { localCommits++; yield null; }
                case "rollback", "close", "clearWarnings" -> null;
                case "getWarnings" -> null;
                case "isClosed" -> false;
                case "toString" -> "Synthetic JDBC Connection";
                default -> throw unsupported("Connection", method.getName());
            });
        }
        public void closeConnection(Connection c) throws SQLException { c.close(); }
        public boolean supportsAggressiveRelease() { return false; }
        public boolean isUnwrappableAs(Class<?> type) { return type.isInstance(this); }
        public <T> T unwrap(Class<T> type) { return type.cast(this); }
    }

    private PreparedStatement statement(Connection connection, String sql) {
        Map<Integer, Object> values = new TreeMap<>();
        return proxy(PreparedStatement.class, (p, method, args) -> switch (method.getName()) {
            case "setLong", "setString", "setTimestamp", "setObject" -> {
                values.put((Integer) args[0], args[1]); yield null;
            }
            case "setQueryTimeout", "setFetchSize", "setMaxRows", "close", "clearWarnings" -> null;
            case "getQueryTimeout", "getMaxRows" -> 0;
            case "isClosed" -> false;
            case "getWarnings" -> null;
            case "getConnection" -> connection;
            case "executeQuery" -> {
                check(sql.startsWith("select ") && sql.contains(" from tickets ") && sql.endsWith("for update"),
                        "Unexpected query: " + sql);
                check(values.equals(Map.of(1, 10L)), "Unexpected query bindings " + values);
                List<Object> columns = Arrays.stream(sql.substring(7, sql.indexOf(" from ")).split(","))
                        .map(col -> Objects.requireNonNull(FIXTURE.get(col.substring(col.lastIndexOf('.') + 1))))
                        .toList();
                System.out.printf("JDBC_STUB %s %s%n", sql, values);
                intercepted.add(new Event("select", sql));
                yield rows((PreparedStatement) p, columns);
            }
            case "executeUpdate" -> {
                var kind = sql.startsWith("update tickets ") ? "update"
                         : sql.startsWith("insert into status_history ") ? "insert" : "unexpected";
                check(!kind.equals("unexpected"), "Unexpected write attempt: " + sql);
                check(values.size() == sql.chars().filter(ch -> ch == '?').count(), "Missing bindings");
                if (kind.equals("update")) {
                    check(Objects.equals(values.get(values.size()), 10L), "Unexpected UPDATE identifier");
                    var assignments = sql.substring(sql.indexOf(" set ") + 5, sql.indexOf(" where ")).split(",");
                    for (int i=0; i<assignments.length; i++) {
                        var column = assignments[i].split("=")[0];
                        Object value = switch(column) {
                            case "status" -> "In Progress";
                            case "description" -> changeDescription ? "Changed synthetic description" : FIXTURE.get(column);
                            default -> FIXTURE.get(column);
                        };
                        check(Objects.equals(value, values.get(i+1)), "Unexpected mapping binding: " + column);
                    }
                } else {
                    check(values.equals(Map.of(1, Timestamp.valueOf(CREATED.plusHours(1)), 2, 12L,
                            3, "New", 4, 10L, 5, "In Progress")), "Unexpected history bindings");
                }
                System.out.printf("JDBC_STUB %s %s%n", sql, values);
                intercepted.add(new Event(kind, sql));
                yield 1;
            }
            case "getGeneratedKeys" -> rows((PreparedStatement) p, List.of(20L));
            default -> throw unsupported("PreparedStatement", method.getName());
        });
    }

    private static ResultSet rows(PreparedStatement statement, List<Object> columns) {
        boolean[] first = {true};
        return proxy(ResultSet.class, (p, method, args) -> switch (method.getName()) {
            case "next" -> { boolean result = first[0]; first[0] = false; yield result; }
            case "getLong", "getString", "getTimestamp", "getObject" -> columns.get((int) args[0] - 1);
            case "getStatement" -> statement;
            case "getMetaData" -> proxy(ResultSetMetaData.class, (metadata, metaMethod, metaArgs) ->
                switch (metaMethod.getName()) {
                    case "getColumnCount" -> columns.size();
                    case "getColumnLabel", "getColumnName" -> "id";
                    case "getColumnType" -> Types.BIGINT;
                    case "getColumnTypeName" -> "BIGINT";
                    case "getPrecision", "getColumnDisplaySize" -> 19;
                    case "getScale" -> 0;
                    default -> throw unsupported("ResultSetMetaData", metaMethod.getName());
                });
            case "findColumn" -> {
                check(columns.size() == 1 && args[0].equals("id"), "Unexpected column label");
                yield 1;
            }
            case "wasNull" -> false;
            case "close" -> null;
            default -> throw unsupported("ResultSet", method.getName());
        });
    }

    private boolean changeDescription;
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private void exercise(SessionFactory factory, String scenario) throws Exception {
        inspected.clear();
        intercepted.clear();
        localCommits = 0;
        changeDescription = scenario.equals("status_and_description");
        try (var session = factory.openSession()) {
            var tx = session.beginTransaction();
            var lookup = TicketRepository.class.getMethod("findByIdForUpdate", Long.class);
            var lock = lookup.getAnnotation(Lock.class).value();
            check(lock == LockModeType.PESSIMISTIC_WRITE, "Repository lock mode changed");
            var ticket = session.createQuery(lookup.getAnnotation(Query.class).value(), Ticket.class)
                    .setParameter("id", 10L).setLockMode(lock).getSingleResult();
            check(ticket != null && ticket.getStatus().equals("New") && session.contains(ticket), "Expected managed fixture");
            if (!scenario.equals("unchanged")) {
                ticket.changeStatus("In Progress");
                if (changeDescription) {
                    // Test-only mutation; the application has no public description update entrypoint.
                    var field = Ticket.class.getDeclaredField("description");
                    field.setAccessible(true);
                    field.set(ticket, "Changed synthetic description");
                }
                session.flush();
                if (scenario.equals("status_and_history")) {
                    session.persist(new StatusHistory(10L, 12L, "New", "In Progress", CREATED.plusHours(1)));
                    session.flush();
                }
            } else {
                session.flush();
            }
            tx.commit();
        }
        check(localCommits == 1 && acquiredConnections == 1, "Expected one JDBC-stub connection and commit");
        var expectedKinds = switch (scenario) {
            case "unchanged" -> List.of("select");
            case "status_and_history" -> List.of("select", "update", "insert");
            default -> List.of("select", "update");
        };
        check(intercepted.stream().map(Event::kind).toList().equals(expectedKinds), "Unexpected JDBC operations: " + intercepted);
        check(inspected.stream().map(Event::sql).toList().equals(intercepted.stream().map(Event::sql).toList()), "Inspector and JDBC stub differ");
        if (!scenario.equals("unchanged")) {
            String expected = changeDescription ? "description=?,status=?" : "status=?";
            check(intercepted.get(1).sql().equals("update tickets set " + expected + " where id=?"),
                    "UPDATE shape differs: " + intercepted.get(1).sql());
        }
        if (scenario.equals("status_and_history")) {
            check(intercepted.get(2).sql().equals("insert into status_history (changed_at,changed_by,from_status,ticket_id,to_status) values (?,?,?,?,?)"),
                    "History INSERT shape differs");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"status_only", "status_and_description", "unchanged", "status_and_history"})
    void flushesOnlyDirtyColumnsWithTheExistingLock(String scenario) throws Exception {
        check("6.6.53.Final".equals(org.hibernate.Version.getVersionString()), "Unexpected Hibernate version");
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", new MySQLDialect(DatabaseVersion.make(8, 2, 0)))
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .applySetting("hibernate.connection.provider_class", new SyntheticJdbc())
                .applySetting("hibernate.hbm2ddl.auto", "none")
                .applySetting("hibernate.implicit_naming_strategy", "org.springframework.boot.orm.jpa.hibernate.SpringImplicitNamingStrategy")
                .applySetting("hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy")
                .applySetting("hibernate.session_factory.statement_inspector", (StatementInspector) sql -> {
                    inspected.add(new Event("statement", sql)); return sql;
                }).build();
        try (var factory = new MetadataSources(registry).addAnnotatedClass(Ticket.class).addAnnotatedClass(StatusHistory.class)
                .buildMetadata().buildSessionFactory()) {
            exercise(factory, scenario);
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
