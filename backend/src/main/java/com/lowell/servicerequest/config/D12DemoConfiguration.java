package com.lowell.servicerequest.config;

import com.lowell.servicerequest.service.D12DemoDatabaseGuard;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

import java.util.Set;

@Configuration(proxyBeanMethods = false)
public class D12DemoConfiguration {

    @Bean
    @Profile("d12-demo & (mysql | d6-local | d10-local | bootstrap)")
    static BeanFactoryPostProcessor rejectConflictingD12Profiles() {
        return factory -> {
            throw new BeanInitializationException("D12 cannot be combined with a historical or bootstrap profile.");
        };
    }

    @Bean
    @Order(0)
    @Profile(D12DemoDatabaseGuard.PROFILE)
    SecurityFilterChain d12ReadOnlyApi(HttpSecurity http) throws Exception {
        var api = PathPatternRequestMatcher.withDefaults().matcher("/api/**");
        return http.securityMatcher(request -> api.matches(request) && !"GET".equals(request.getMethod()))
                .authorizeHttpRequests(requests -> requests.anyRequest().denyAll())
                .build();
    }

    @Bean
    @Profile(D12DemoDatabaseGuard.PROFILE)
    HikariDataSource d12DataSource(Environment environment) {
        var pool = GuardedDataSource.open(environment, D12DemoDatabaseGuard.SETTINGS_PROFILE,
                D12DemoDatabaseGuard::verifyStartup, true);
        org.slf4j.LoggerFactory.getLogger(D12DemoConfiguration.class)
                .info("D12 demo startup database identity, verified TLS and read-only grants confirmed.");
        return pool;
    }

    static void requireReadOnlyConfiguration(Environment environment) {
        if (!"none".equals(environment.getProperty("spring.jpa.hibernate.ddl-auto"))
                || !"never".equals(environment.getProperty("spring.sql.init.mode"))
                || !"false".equals(environment.getProperty("spring.jpa.generate-ddl"))
                || !"false".equals(environment.getProperty("spring.flyway.enabled"))
                || !"false".equals(environment.getProperty("spring.liquibase.enabled"))) {
            throw new BeanInitializationException("D12 requires database initialization to be disabled.");
        }
        for (String key : Set.of("hibernate.hbm2ddl.auto", "jakarta.persistence.schema-generation.database.action",
                "javax.persistence.schema-generation.database.action")) {
            if (!"none".equals(environment.getProperty("spring.jpa.properties." + key, "none"))) {
                throw new BeanInitializationException("D12 rejects conflicting schema generation overrides.");
            }
        }
    }
}
