package com.lowell.servicerequest;

import com.lowell.servicerequest.config.D6LocalConfiguration;
import com.lowell.servicerequest.controller.TicketController;
import com.lowell.servicerequest.service.D6DatabaseGuard;
import com.lowell.servicerequest.service.DatabaseUserDetailsService;
import com.lowell.servicerequest.service.TicketService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class TicketApiProfileTests {

    @ParameterizedTest
    @ValueSource(strings = {"", "mysql", "d6-local", "bootstrap", "d6-local,bootstrap", "mysql,d6-local,bootstrap"})
    void d6BeansAreAbsentWithoutAnEligibleLocalProfile(String profiles) {
        new ApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=" + profiles)
                .withUserConfiguration(TicketController.class, TicketService.class,
                        DatabaseUserDetailsService.class, D6LocalConfiguration.class, D6DatabaseGuard.class)
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean(TicketController.class)
                        .doesNotHaveBean(TicketService.class)
                        .doesNotHaveBean(D6DatabaseGuard.class)
                        .doesNotHaveBean(DatabaseUserDetailsService.class)
                        .doesNotHaveBean(D6LocalConfiguration.class));
    }
}
