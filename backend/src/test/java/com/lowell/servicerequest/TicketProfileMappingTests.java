package com.lowell.servicerequest;

import com.lowell.servicerequest.config.D10LocalConfiguration;
import com.lowell.servicerequest.config.D12DemoConfiguration;
import com.lowell.servicerequest.config.D12WriterConfiguration;
import com.lowell.servicerequest.config.D6LocalConfiguration;
import com.lowell.servicerequest.entity.Ticket;
import com.lowell.servicerequest.service.D10DatabaseGuard;
import com.lowell.servicerequest.service.D12DemoDatabaseGuard;
import com.lowell.servicerequest.service.D12WriterDatabaseGuard;
import com.lowell.servicerequest.service.D6DatabaseGuard;
import com.lowell.servicerequest.service.DatabaseGuard;
import org.hibernate.annotations.DynamicUpdate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.boot.test.context.TestConfiguration;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

class TicketProfileMappingTests {
    @TestConfiguration(proxyBeanMethods = false)
    @ImportAutoConfiguration(DataSourceAutoConfiguration.class)
    static class DataSourceSelection {}

    @ParameterizedTest
    @CsvSource({
            "mysql+d6-local, dataSource, D6DatabaseGuard, application-mysql.properties",
            "mysql+d10-local, d10DataSource, D10DatabaseGuard, application-mysql.properties",
            "d12-demo, d12DataSource, D12DemoDatabaseGuard, application-d12-demo.properties",
            "d12-4-writer, d12WriterDataSource, D12WriterDatabaseGuard, application-d12-4-writer.properties"
    })
    void selectsOnlyTheProfileDataSourceAndGuardWithoutCreatingThem(
            String profiles, String dataSource, String guard, String configFile) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles(profiles.split("\\+"));
            new ConfigDataApplicationContextInitializer().initialize(context);
            context.register(DataSourceSelection.class, D6LocalConfiguration.class, D10LocalConfiguration.class,
                    D12DemoConfiguration.class, D12WriterConfiguration.class, D6DatabaseGuard.class,
                    D10DatabaseGuard.class, D12DemoDatabaseGuard.class, D12WriterDatabaseGuard.class);
            // Register the production bean definitions without calling database factories.
            context.addBeanFactoryPostProcessor(factory -> {
                for (String name : factory.getBeanDefinitionNames()) {
                    factory.getBeanDefinition(name).setLazyInit(true);
                }
            });
            context.refresh();

            assertThat(context.getEnvironment().getPropertySources().stream().map(source -> source.getName()))
                    .anyMatch(name -> name.contains(configFile));
            assertThat(context.getBeanNamesForType(DataSource.class, false, false)).containsExactly(dataSource);
            var guards = context.getBeanNamesForType(DatabaseGuard.class, false, false);
            assertThat(guards).hasSize(1);
            assertThat(context.getType(guards[0], false).getSimpleName()).isEqualTo(guard);
            assertThat(context.getBeanFactory().containsSingleton(dataSource)).isFalse();
            assertThat(Ticket.class.isAnnotationPresent(DynamicUpdate.class)).isTrue();
            System.out.printf("PROFILE_SELECTION %s %s %s %s DynamicUpdate%n", profiles, configFile, dataSource, guard);
        }
    }
}
