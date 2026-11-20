package com.lowell.servicerequest;

import com.lowell.servicerequest.config.DatabaseSettings;
import com.lowell.servicerequest.service.D10DatabaseGuard;
import com.lowell.servicerequest.service.DatabaseGuard;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles({"mysql", "d10-local"})
@EnabledIfEnvironmentVariable(named = "RUN_D10_MYSQL_INTEGRATION", matches = "true")
class D10MySqlConnectionIntegrationTest {

    @Autowired
    private org.springframework.core.env.Environment environment;
    @Autowired
    private HikariDataSource pool;
    @Autowired
    private DatabaseGuard guard;

    @Test
    @Transactional(readOnly = true)
    void readsIdentityTlsSchemaAndGrantsOnTheProjectDataSource() {
        var settings = DatabaseSettings.bind(environment, "d10-local");
        var expected = settings.identity();
        assertThat(pool.getJdbcUrl()).isEqualTo(settings.jdbcUrl());
        assertThat(guard).isInstanceOf(D10DatabaseGuard.class);
        guard.requireIsolatedDatabase();
        var jdbc = new JdbcTemplate(pool);

        assertThat(jdbc.query("SELECT VERSION(), CURRENT_USER(), DATABASE(), @@server_uuid",
                (row, n) -> List.of(row.getString(1), row.getString(2), row.getString(3), row.getString(4))))
                .containsExactly(List.of("8.2.0", expected.account(), expected.schema(),
                        expected.serverUuid()));
        var ssl = jdbc.queryForMap("SHOW SESSION STATUS LIKE 'Ssl_cipher'");
        assertThat((String) ssl.get("Value")).isNotBlank();
        assertThat(jdbc.queryForMap("SHOW VARIABLES LIKE 'have_ssl'")).containsEntry("Value", "YES");
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(TABLE_NAME, ':', ENGINE, ':', TABLE_COLLATION)
                FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() ORDER BY TABLE_NAME
                """, String.class)).containsExactly(
                "categories:InnoDB:utf8mb4_0900_ai_ci", "status_history:InnoDB:utf8mb4_0900_ai_ci",
                "tickets:InnoDB:utf8mb4_0900_ai_ci", "users:InnoDB:utf8mb4_0900_ai_ci");
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(TABLE_NAME, ':', GROUP_CONCAT(COLUMN_NAME ORDER BY ORDINAL_POSITION))
                FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() GROUP BY TABLE_NAME
                """, String.class)).containsExactlyInAnyOrder(
                "categories:id,name", "status_history:id,ticket_id,changed_by,from_status,to_status,changed_at",
                "tickets:id,title,description,category_id,created_by,status,created_at",
                "users:id,username,password_hash,role,created_at");
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(TABLE_NAME, ':', INDEX_NAME, ':', GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX))
                FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() GROUP BY TABLE_NAME, INDEX_NAME
                """, String.class)).containsExactlyInAnyOrder(
                "categories:PRIMARY:id", "categories:uq_categories_name:name",
                "users:PRIMARY:id", "users:uq_users_username:username",
                "tickets:PRIMARY:id", "tickets:idx_tickets_category:category_id",
                "tickets:idx_tickets_creator:created_by", "tickets:idx_tickets_status_created:status,created_at,id",
                "status_history:PRIMARY:id", "status_history:idx_history_actor:changed_by",
                "status_history:idx_history_ticket_time:ticket_id,changed_at,id");
        assertThat(jdbc.queryForList("""
                SELECT CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA = DATABASE()
                    AND CONSTRAINT_TYPE = 'CHECK' AND ENFORCED = 'YES'
                """, String.class)).containsExactlyInAnyOrder("chk_categories_name_nonblank",
                "chk_history_transition", "chk_tickets_description_nonblank", "chk_tickets_status",
                "chk_tickets_title_nonblank", "chk_users_role", "chk_users_username_nonblank");
        assertThat(jdbc.queryForList("""
                SELECT CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA = DATABASE()
                    AND CONSTRAINT_TYPE = 'FOREIGN KEY'
                """, String.class)).containsExactlyInAnyOrder(
                "fk_history_actor", "fk_history_ticket", "fk_tickets_category", "fk_tickets_creator");
        assertThat(jdbc.queryForList("SHOW GRANTS", String.class)).containsExactlyInAnyOrder(
                "GRANT USAGE ON *.*" + expected.grantee(),
                "GRANT SELECT, INSERT, UPDATE, DELETE ON `" + expected.schema() + "`.*" + expected.grantee());
        System.out.println("PASS D10 JDBC MySQL 8.2.0 " + expected.account() + " "
                + expected.schema() + " " + expected.serverUuid() + " " + ssl.get("Value"));
    }

    @Test
    void refusesTheSameAccountWithoutTls() {
        SQLException rejection = org.junit.jupiter.api.Assertions.assertThrows(SQLException.class, () -> {
            // Public key retrieval isolates the server's REQUIRE SSL check from the driver's authentication setup.
            String noTls = pool.getJdbcUrl() + "?sslMode=DISABLED&allowPublicKeyRetrieval=true";
            try (var connection = DriverManager.getConnection(noTls, pool.getUsername(), pool.getPassword())) {
                // Only attempt authentication. A successful connection fails the test.
            }
        });
        assertThat(rejection.getSQLState()).isEqualTo("28000");
        assertThat(rejection.getErrorCode()).isEqualTo(1045);
        System.out.println("PASS D10 non-TLS authentication refused: SQLState=28000, error=1045");
    }
}
