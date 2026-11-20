package com.lowell.servicerequest.config;

import com.lowell.servicerequest.service.D10DatabaseGuard;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
public class D10LocalConfiguration {

    @Bean
    @Profile("d6-local & d10-local")
    static BeanFactoryPostProcessor rejectConflictingLocalProfiles() {
        return factory -> {
            throw new BeanInitializationException("d6-local and d10-local cannot be active together.");
        };
    }

    @Bean
    @Profile(D10DatabaseGuard.PROFILE)
    HikariDataSource d10DataSource(Environment environment) {
        return GuardedDataSource.open(environment, D10DatabaseGuard.SETTINGS_PROFILE,
                GuardedDataSource::verifyLegacy, false);
    }
}
