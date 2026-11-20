package com.lowell.servicerequest.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class D12DemoConfigurationTests {

    @ParameterizedTest
    @ValueSource(strings = {"d6-local", "d10-local", "bootstrap", "mysql"})
    void conflictsAreRejectedBeforeAnApplicationBeanIsCreated(String otherProfile) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles("d12-demo", otherProfile);
            context.register(D12DemoConfiguration.class);
            context.registerBean("unreachable", String.class, () -> {
                throw new AssertionError("Application bean was reached");
            });
            assertThatThrownBy(context::refresh).hasMessageContaining("D12 cannot be combined");
        }
    }

    @Test
    void historicalProfilesDoNotActivateD12Beans() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles("mysql", "d10-local");
            context.register(D12DemoConfiguration.class);
            context.refresh();
            assertThat(context.containsBean("d12DataSource")).isFalse();
            assertThat(context.containsBean("d12ReadOnlyApi")).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"spring.jpa.hibernate.ddl-auto", "spring.sql.init.mode",
            "spring.jpa.generate-ddl", "spring.flyway.enabled", "spring.liquibase.enabled",
            "spring.jpa.properties.hibernate.hbm2ddl.auto",
            "spring.jpa.properties.jakarta.persistence.schema-generation.database.action",
            "spring.jpa.properties.javax.persistence.schema-generation.database.action"})
    void rejectsOverridesThatMightMutateTheDatabase(String property) {
        var environment = new MockEnvironment()
                .withProperty("spring.jpa.hibernate.ddl-auto", "none")
                .withProperty("spring.sql.init.mode", "never")
                .withProperty("spring.jpa.generate-ddl", "false")
                .withProperty("spring.flyway.enabled", "false")
                .withProperty("spring.liquibase.enabled", "false");
        D12DemoConfiguration.requireReadOnlyConfiguration(environment);
        environment.setProperty(property, "unexpected");
        assertThatThrownBy(() -> D12DemoConfiguration.requireReadOnlyConfiguration(environment))
                .hasMessageContaining("D12");
    }
}
