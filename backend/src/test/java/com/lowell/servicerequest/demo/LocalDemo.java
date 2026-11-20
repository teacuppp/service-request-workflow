package com.lowell.servicerequest.demo;

import com.lowell.servicerequest.config.LocalWebConfiguration;
import com.lowell.servicerequest.config.SecurityConfiguration;
import com.lowell.servicerequest.controller.CategoryController;
import com.lowell.servicerequest.controller.SessionController;
import com.lowell.servicerequest.controller.TicketController;
import com.lowell.servicerequest.entity.ApplicationUser;
import com.lowell.servicerequest.entity.Category;
import com.lowell.servicerequest.entity.StatusHistory;
import com.lowell.servicerequest.entity.Ticket;
import com.lowell.servicerequest.repository.CategoryRepository;
import com.lowell.servicerequest.repository.StatusHistoryRepository;
import com.lowell.servicerequest.repository.TicketRepository;
import com.lowell.servicerequest.repository.UserRepository;
import com.lowell.servicerequest.security.CurrentActorProvider;
import com.lowell.servicerequest.service.CategoryDirectory;
import com.lowell.servicerequest.service.DatabaseGuard;
import com.lowell.servicerequest.service.DatabaseUserDetailsService;
import com.lowell.servicerequest.service.TicketService;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Test-classpath only. Reuses the Writer API test's repository and transaction substitutes. */
public final class LocalDemo {
    public static void main(String[] args) {
        if (args.length > 1 || args.length == 1 && !args[0].matches("[0-9]{1,5}")) {
            throw new IllegalArgumentException("Use an optional numeric loopback port.");
        }
        int port = args.length == 0 ? 0 : Integer.parseInt(args[0]);
        if (port > 65535 || port > 0 && port < 1024 || List.of(3306, 23306, 23307).contains(port)) {
            throw new IllegalArgumentException("Choose an unused local HTTP port or 0.");
        }
        if (!new ClassPathResource("ui/frontend/index.html").exists()) {
            throw new IllegalStateException("Build the packaged UI before running the demo.");
        }
        var app = new SpringApplication(Fixture.class);
        var context = (ServletWebServerApplicationContext) app.run(
                "--spring.config.location=optional:classpath:/application.properties",
                "--spring.profiles.active=d12-4-writer", "--server.address=127.0.0.1", "--server.port=" + port,
                "--server.tomcat.threads.max=1", "--server.tomcat.threads.min-spare=1",
                "--server.servlet.session.cookie.http-only=true", "--server.servlet.session.cookie.same-site=lax");
        System.out.println("DAY6_FIXTURE_PORT=" + context.getWebServer().getPort());
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class,
            JpaRepositoriesAutoConfiguration.class, UserDetailsServiceAutoConfiguration.class})
    @EnableTransactionManagement
    @Import({SecurityConfiguration.class, LocalWebConfiguration.class, SessionController.class, CategoryController.class,
            TicketController.class, TicketService.class, CategoryDirectory.class, CurrentActorProvider.class,
            DatabaseUserDetailsService.class})
    static class Fixture {
        @Bean
        DatabaseGuard isolatedFixtureGuard(ListableBeanFactory beans) {
            DatabaseGuard guard = () -> {
                if (beans.getBeanNamesForType(DataSource.class, false, false).length != 0) {
                    throw new DatabaseGuard.Rejected("Unexpected data source in the local fixture.");
                }
            };
            guard.requireIsolatedDatabase();
            return guard;
        }

        @Bean
        PlatformTransactionManager fixtureTransactions() {
            var transactions = mock(PlatformTransactionManager.class);
            when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
            return transactions;
        }

        @Bean
        UserRepository users(PasswordEncoder encoder) {
            String passwordHash = encoder.encode("local-demo-only");
            var users = mock(UserRepository.class);
            var requesterA = user(1L, "requester-a", "Requester", passwordHash);
            var requesterB = user(2L, "requester-b", "Requester", passwordHash);
            var administrator = user(3L, "administrator", "Administrator", passwordHash);
            when(users.findByUsername("requester-a")).thenReturn(Optional.of(requesterA));
            when(users.findByUsername("requester-b")).thenReturn(Optional.of(requesterB));
            when(users.findByUsername("administrator")).thenReturn(Optional.of(administrator));
            return users;
        }

        @Bean
        CategoryRepository categories() {
            var categories = mock(CategoryRepository.class);
            when(categories.existsById(1L)).thenReturn(true);
            when(categories.existsById(2L)).thenReturn(true);
            var rows = List.of(category(2L, "Facilities"), category(1L, "IT"));
            when(categories.findAllByOrderByNameAscIdAsc()).thenReturn(rows);
            return categories;
        }

        @Bean
        TicketRepository tickets() {
            var tickets = mock(TicketRepository.class);
            // Tomcat runs one request at a time in this fixture. All state is discarded on restart.
            Map<Long, Ticket> rows = new LinkedHashMap<>();
            seed(rows, 101L, 1L, "Meeting room display", "The display loses its signal in the afternoon.");
            seed(rows, 102L, 2L, "Break room lighting", "A ceiling light no longer turns on.");
            when(tickets.findById(any())).thenAnswer(call -> Optional.ofNullable(rows.get(call.getArgument(0))));
            when(tickets.findByIdForUpdate(any())).thenAnswer(call -> Optional.ofNullable(rows.get(call.getArgument(0))));
            when(tickets.findByIdAndCreatedBy(any(), any())).thenAnswer(call -> {
                Long owner = call.getArgument(1);
                return Optional.ofNullable(rows.get(call.getArgument(0))).filter(ticket -> owner.equals(ticket.getCreatedBy()));
            });
            when(tickets.findAllByOrderByCreatedAtDescIdDesc()).thenAnswer(call -> sortedTickets(rows));
            when(tickets.findAllByCreatedByOrderByCreatedAtDescIdDesc(any())).thenAnswer(call -> {
                Long owner = call.getArgument(0);
                return sortedTickets(rows).stream().filter(ticket -> owner.equals(ticket.getCreatedBy())).toList();
            });
            when(tickets.save(any(Ticket.class))).thenAnswer(call -> {
                Ticket ticket = call.getArgument(0);
                long id = rows.size() + 101L;
                ReflectionTestUtils.setField(ticket, "id", id);
                rows.put(id, ticket);
                return ticket;
            });
            return tickets;
        }

        @Bean
        StatusHistoryRepository history() {
            var history = mock(StatusHistoryRepository.class);
            List<StatusHistory> rows = new ArrayList<>();
            when(history.findAllByTicketIdOrderByChangedAtDescIdDesc(any())).thenAnswer(call -> {
                Long id = call.getArgument(0);
                return rows.stream().filter(event -> id.equals(event.getTicketId()))
                        .sorted(Comparator.comparing(StatusHistory::getChangedAt).thenComparing(StatusHistory::getId).reversed())
                        .toList();
            });
            when(history.save(any(StatusHistory.class))).thenAnswer(call -> {
                StatusHistory event = call.getArgument(0);
                ReflectionTestUtils.setField(event, "id", (long) rows.size() + 1);
                rows.add(event);
                return event;
            });
            return history;
        }

        private static List<Ticket> sortedTickets(Map<Long, Ticket> rows) {
            return rows.values().stream().sorted(Comparator.comparing(Ticket::getCreatedAt)
                    .thenComparing(Ticket::getId).reversed()).toList();
        }

        private static void seed(Map<Long, Ticket> rows, Long id, Long owner, String title, String description) {
            Ticket ticket = Ticket.open(title, description, 2L, owner, LocalDateTime.of(2026, 1, 1, 9, 0));
            ReflectionTestUtils.setField(ticket, "id", id);
            rows.put(id, ticket);
        }

        private static ApplicationUser user(Long id, String username, String role, String passwordHash) {
            ApplicationUser user = mock(ApplicationUser.class);
            when(user.getId()).thenReturn(id);
            when(user.getUsername()).thenReturn(username);
            when(user.getRole()).thenReturn(role);
            when(user.getPasswordHash()).thenReturn(passwordHash);
            return user;
        }

        private static Category category(Long id, String name) {
            Category category = mock(Category.class);
            when(category.getId()).thenReturn(id);
            when(category.getName()).thenReturn(name);
            return category;
        }
    }
}
