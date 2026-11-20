package com.lowell.servicerequest;

import com.lowell.servicerequest.config.D6LocalConfiguration;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static com.lowell.servicerequest.SyntheticDatabase.PREFIX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

class D6DataSourceConfigurationTests {

    @TempDir Path material;

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(D6LocalConfiguration.class)
            .withPropertyValues("spring.profiles.active=mysql,d6-local");

    @Test
    void acceptsCompleteConfigurationAndMatchingIdentityBeforeExposingPool() throws Exception {
        var captured = new AtomicReference<HikariConfig>();
        var connection = SyntheticDatabase.connection("fixture_user@192.0.2.15", "fixture_db",
                SyntheticDatabase.UUID, true);
        try (var pools = SyntheticDatabase.pool(captured, connection)) {
            context.withPropertyValues(SyntheticDatabase.arguments(SyntheticDatabase.properties(material)))
                    .run(application -> assertThat(application).hasSingleBean(HikariDataSource.class));
            assertThat(pools.constructed()).hasSize(1);
            assertThat(captured.get().getJdbcUrl()).isEqualTo(SyntheticDatabase.URL);
            assertThat(captured.get().getDataSourceProperties())
                    .containsEntry("sslMode", "VERIFY_IDENTITY")
                    .containsEntry("fallbackToSystemTrustStore", "false")
                    .containsEntry("trustCertificateKeyStoreType", "PKCS12")
                    .containsEntry("autoReconnect", "false");
            verify(connection).close();
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"jdbc:mysql://127.0.0.1:33444/another_schema", "jdbc:mysql://192.0.2.99:33444/fixture_db",
            "jdbc:mysql://127.0.0.1:33444/fixture_db?sslMode=PREFERRED",
            "jdbc:mysql://127.0.0.1:33444/fixture_db?fallbackToSystemTrustStore=true"})
    void rejectsUnsafeUrlBeforePoolCreation(String url) throws Exception {
        var settings = SyntheticDatabase.properties(material);
        if (url == null) settings.remove(PREFIX + "jdbc-url");
        else settings.put(PREFIX + "jdbc-url", url);
        assertRejectedBeforePool(settings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"identity.schema", "identity.server-uuid", "ssl-mode", "truststore-file",
            "truststore-sha256", "identity.username", "identity.account-host", "truststore-password-file", "password-file"})
    void rejectsMissingMandatoryConfigurationBeforePoolCreation(String field) throws Exception {
        var settings = SyntheticDatabase.properties(material);
        settings.remove(PREFIX + field);
        assertRejectedBeforePool(settings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"truststore-sha256=invalid", "truststore-sha256=" +
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "identity.username=root",
            "identity.account-host=%", "identity.account-host=probe_host", "ssl-mode=REQUIRED", "ssl-mode=DISABLED"})
    void rejectsInvalidPinAccountOrTlsBeforePoolCreation(String setting) throws Exception {
        var settings = SyntheticDatabase.properties(material);
        var override = setting.split("=", 2);
        settings.put(PREFIX + override[0], override[1]);
        assertRejectedBeforePool(settings);
    }

    @Test
    void rejectsAnAlternativeDataSourceBeforePoolCreation() throws Exception {
        try (var pools = SyntheticDatabase.pool(new AtomicReference<>(), null)) {
            context.withPropertyValues(SyntheticDatabase.arguments(SyntheticDatabase.properties(material)))
                    .withBean("replacement", javax.sql.DataSource.class, () -> {
                        throw new AssertionError("Alternate data source construction was reached");
                    })
                    .run(application -> assertThat(application).hasFailed().getFailure()
                            .hasMessageContaining("exactly the guarded data source"));
            assertThat(pools.constructed()).isEmpty();
        }
    }

    @Test
    void refusesWhenTheConfiguredTruststoreFileDoesNotExist() throws Exception {
        var settings = SyntheticDatabase.properties(material);
        java.nio.file.Files.delete(Path.of(settings.get(PREFIX + "truststore-file")));
        assertRejectedBeforePool(settings);
    }

    @Test
    void rejectsTruststoreSymlinkBeforePoolCreation() throws Exception {
        var settings = SyntheticDatabase.properties(material);
        var link = material.toRealPath().resolve("replacement.p12");
        java.nio.file.Files.createSymbolicLink(link, Path.of(settings.get(PREFIX + "truststore-file")));
        settings.put(PREFIX + "truststore-file", link.toString());
        assertRejectedBeforePool(settings);
    }

    @Test
    void rejectsUnexpectedRuntimeIdentityAndClosesBothConnectionAndPool() throws Exception {
        assertStartupRejected(SyntheticDatabase.connection("fixture_user@192.0.2.15", "unexpected",
                SyntheticDatabase.UUID, true));
    }

    @Test
    void rejectsMissingRuntimeTlsAndClosesBothConnectionAndPool() throws Exception {
        assertStartupRejected(SyntheticDatabase.connection("fixture_user@192.0.2.15", "fixture_db",
                SyntheticDatabase.UUID, false));
    }

    private void assertRejectedBeforePool(java.util.Map<String, String> settings) {
        try (var pools = SyntheticDatabase.pool(new AtomicReference<>(), null)) {
            context.withPropertyValues(SyntheticDatabase.arguments(settings))
                    .run(application -> assertThat(application).hasFailed());
            assertThat(pools.constructed()).isEmpty();
        }
    }

    private void assertStartupRejected(java.sql.Connection connection) throws Exception {
        try (var pools = SyntheticDatabase.pool(new AtomicReference<>(), connection)) {
            context.withPropertyValues(SyntheticDatabase.arguments(SyntheticDatabase.properties(material)))
                    .run(application -> assertThat(application).hasFailed());
            assertThat(pools.constructed()).hasSize(1);
            verify(connection).close();
            verify(pools.constructed().getFirst()).close();
        }
    }
}
