package com.lowell.servicerequest.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@Profile("mysql & !d6-local & !d10-local & !d12-demo & !d12-4-writer & !bootstrap")
class HistoricalMysqlConfiguration {
    @Bean
    HikariDataSource historicalMysqlDataSource(Environment environment) {
        return GuardedDataSource.open(environment, "mysql", GuardedDataSource::verifyLegacy, true);
    }
}
