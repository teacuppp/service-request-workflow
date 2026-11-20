package com.lowell.servicerequest.config;

import com.lowell.servicerequest.service.D6DatabaseGuard;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.util.Arrays;

@Configuration(proxyBeanMethods = false)
@Profile(D6DatabaseGuard.PROFILE)
public class D6LocalConfiguration {

    @Bean
    static BeanFactoryPostProcessor rejectAlternateDataSources() {
        return factory -> {
            if (!Arrays.equals(factory.getBeanNamesForType(DataSource.class, false, false),
                    new String[]{"dataSource"})) {
                throw new BeanInitializationException("D6 requires exactly the guarded data source.");
            }
        };
    }

    @Bean
    HikariDataSource dataSource(Environment environment) {
        return GuardedDataSource.open(environment, D6DatabaseGuard.SETTINGS_PROFILE,
                GuardedDataSource::verifyLegacy, false);
    }
}
