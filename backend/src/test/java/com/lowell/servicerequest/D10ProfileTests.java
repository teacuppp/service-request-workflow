package com.lowell.servicerequest;

import com.lowell.servicerequest.config.D10LocalConfiguration;
import com.lowell.servicerequest.config.D6LocalConfiguration;
import com.lowell.servicerequest.service.D10DatabaseGuard;
import com.lowell.servicerequest.service.D6DatabaseGuard;
import com.lowell.servicerequest.service.DatabaseGuard;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import com.zaxxer.hikari.HikariConfig;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class D10ProfileTests {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withBean(EntityManagerFactory.class, () -> mock(EntityManagerFactory.class))
            .withUserConfiguration(D10LocalConfiguration.class, D6LocalConfiguration.class,
                    D6DatabaseGuard.class, D10DatabaseGuard.class)
            .withPropertyValues("spring.jpa.hibernate.ddl-auto=none", "spring.sql.init.mode=never");

    @TempDir Path material;

    @Test
    void d6UsesItsOriginalGuard() throws Exception {
        verifyProfile("mysql,d6-local", D6DatabaseGuard.class, D10DatabaseGuard.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"mysql,d10-local", "d10-local,mysql"})
    void d10UsesOnlyItsDedicatedGuardAndPool(String profiles) throws Exception {
        verifyProfile(profiles, D10DatabaseGuard.class, D6DatabaseGuard.class);
    }

    private void verifyProfile(String profiles, Class<? extends DatabaseGuard> selected,
                               Class<? extends DatabaseGuard> excluded) throws Exception {
        var cfg = new AtomicReference<HikariConfig>();
        var connection = SyntheticDatabase.connection("fixture_user@192.0.2.15", "fixture_db",
                SyntheticDatabase.UUID, true);
        try (var pools = SyntheticDatabase.pool(cfg, connection)) {
            context.withPropertyValues(SyntheticDatabase.arguments(SyntheticDatabase.properties(material, selected == D6DatabaseGuard.class
                            ? "d6-local" : "d10-local")))
                    .withPropertyValues("spring.profiles.active=" + profiles,
                            "spring.datasource.url=ignored-url", "spring.datasource.username=ignored-user")
                    .run(application -> assertThat(application).hasSingleBean(DatabaseGuard.class)
                            .hasSingleBean(selected).doesNotHaveBean(excluded).hasSingleBean(HikariDataSource.class));
            assertThat(pools.constructed()).hasSize(1);
            assertThat(cfg.get().getJdbcUrl()).isEqualTo(SyntheticDatabase.URL);
            assertThat(cfg.get().getUsername()).isEqualTo(SyntheticDatabase.USER);
        }
    }

    @Test
    void refusesBothLocalProfilesBeforePoolCreation() {
        context.withPropertyValues("spring.profiles.active=mysql,d6-local,d10-local")
                .run(application -> assertThat(application).hasFailed().getFailure()
                        .hasMessageContaining("d6-local and d10-local cannot be active together"));
    }

    @Test
    void refusesMissingD10PasswordFileEvenWhenGenericPasswordExists() throws Exception {
        var settings = SyntheticDatabase.properties(material, "d10-local");
        settings.remove("workflow.database.d10-local.password-file");
        context.withPropertyValues(SyntheticDatabase.arguments(settings))
                .withPropertyValues("spring.profiles.active=mysql,d10-local", "spring.datasource.password=fixture")
                .run(application -> assertThat(application).hasFailed().getFailure()
                        .hasStackTraceContaining("Missing or invalid guarded database configuration"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "mysql", "d10-local", "mysql,d10-local,bootstrap"})
    void noD10GuardOrDataSourceWithoutEligibleProfiles(String profiles) {
        context.withPropertyValues("spring.profiles.active=" + profiles)
                .run(application -> assertThat(application).hasNotFailed()
                        .doesNotHaveBean(DatabaseGuard.class).doesNotHaveBean(HikariDataSource.class));
    }
}
