package com.lowell.servicerequest.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class D12WriterConfigurationTests {
    @ParameterizedTest
    @ValueSource(strings = {"d6-local", "d10-local", "d12-demo", "bootstrap", "mysql"})
    void rejectsMixedProfilesBeforeCreatingAnyApplicationBean(String other) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles("d12-4-writer", other);
            context.register(D12WriterConfiguration.class);
            context.registerBean("unreachable", String.class, () -> { throw new AssertionError(); });
            assertThatThrownBy(context::refresh).hasMessageContaining("exclusive database profile");
        }
    }

    @Test
    void missingWriterMaterialFailsBeforeOpeningAPoolOrUsingFallbackUrls() {
        var config = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:mysql://invalid.example/never")
                .withProperty("spring.jpa.hibernate.ddl-auto", "none")
                .withProperty("spring.sql.init.mode", "never")
                .withProperty("spring.jpa.generate-ddl", "false")
                .withProperty("spring.flyway.enabled", "false")
                .withProperty("spring.liquibase.enabled", "false");
        assertThatThrownBy(() -> new D12WriterConfiguration().d12WriterDataSource(config))
                .hasMessageContaining("Missing or invalid guarded database configuration");
    }
}
