package com.lowell.servicerequest.config;

import com.lowell.servicerequest.service.D12WriterDatabaseGuard;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
public class D12WriterConfiguration {

    @Bean
    @Profile("d12-4-writer & (d12-demo | d6-local | d10-local | bootstrap | mysql)")
    static BeanFactoryPostProcessor rejectConflictingWriterProfiles() {
        return factory -> {
            throw new BeanInitializationException("D12 Writer requires an exclusive database profile.");
        };
    }

    @Bean
    @Profile(D12WriterDatabaseGuard.PROFILE)
    HikariDataSource d12WriterDataSource(Environment environment) {
        return GuardedDataSource.openWriter(environment, D12WriterDatabaseGuard.SETTINGS_PROFILE,
                D12WriterDatabaseGuard::verifyStartup);
    }
}
