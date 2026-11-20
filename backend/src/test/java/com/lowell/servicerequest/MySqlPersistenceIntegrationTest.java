package com.lowell.servicerequest;

import com.lowell.servicerequest.config.DatabaseSettings;
import com.lowell.servicerequest.entity.Category;
import com.lowell.servicerequest.entity.Ticket;
import com.lowell.servicerequest.repository.CategoryRepository;
import com.lowell.servicerequest.repository.TicketRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

// import java.util.Optional;
// import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfEnvironmentVariable(named = "RUN_MYSQL_INTEGRATION", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("mysql")
@Transactional
class MySqlPersistenceIntegrationTest {

    @Autowired
    private org.springframework.core.env.Environment environment;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private TicketRepository ticketRepository;

    @Test
    void readsD4SeedDataFromMySql() {
        Object[] identity = (Object[]) entityManager
                .createNativeQuery("SELECT CURRENT_USER(), DATABASE()")
                .getSingleResult();
        var expected = DatabaseSettings.bind(environment, "mysql").identity();
        assertThat(identity).containsExactly(expected.account(), expected.schema());

        List<Category> categories = categoryRepository.findAll(Sort.by("id"));
        assertThat(categories).hasSize(2)
                .extracting(Category::getId, Category::getName)
                .containsExactly(tuple(1L, "IT Support"), tuple(2L, "Facilities"));

        List<Ticket> tickets = ticketRepository.findAll(Sort.by("id"));
        assertThat(tickets).hasSize(4)
                .extracting(Ticket::getId, Ticket::getTitle, Ticket::getDescription,
                        Ticket::getCategoryId, Ticket::getCreatedBy, Ticket::getStatus, Ticket::getCreatedAt)
                .containsExactly(
                        tuple(1001L, "Shared printer paper jam",
                                "The printer near reception was showing a paper jam and could not print.",
                                1L, 2L, "Resolved", LocalDateTime.parse("2026-11-06T02:20:00")),
                        tuple(1002L, "Ceiling light needs attention",
                                "A light above the shared work area is flickering and needs to be checked.",
                                2L, 2L, "New", LocalDateTime.parse("2026-11-07T03:05:00")),
                        tuple(1003L, "Meeting room display flickering",
                                "The shared display flickers during presentations in the small meeting room.",
                                1L, 1L, "In Progress", LocalDateTime.parse("2026-11-07T06:30:00")),
                        tuple(1004L, "External monitor not detected",
                                "The desk monitor stays blank when connected to a laptop through the docking station.",
                                1L, 1L, "New", LocalDateTime.parse("2026-11-08T01:15:00")));

        System.out.printf("D5-2 CURRENT_USER()=%s DATABASE()=%s%n", identity[0], identity[1]);
        System.out.printf("D5-2 categories=%d tickets=%d%n", categories.size(), tickets.size());
        categories.forEach(category -> System.out.printf("D5-2 category %d | %s%n",
                category.getId(), category.getName()));
        tickets.forEach(ticket -> System.out.printf(
                "D5-2 ticket %d | %s | category_id=%d | created_by=%d | %s | %s UTC%n",
                ticket.getId(), ticket.getTitle(), ticket.getCategoryId(), ticket.getCreatedBy(),
                ticket.getStatus(), ticket.getCreatedAt()));
    }




        @Test
        void shouldFindCategoryByName() {

        // 查询存在的类别
        Optional<Category> result =
                categoryRepository.findByName("IT Support");

        // 确认查到了结果
        assertTrue(result.isPresent());

        // 确认主键和名称正确
        Category category = result.orElseThrow();
        assertEquals(1L, category.getId());
        assertEquals("IT Support", category.getName());

        // 查询不存在的类别
        Optional<Category> missing =
                categoryRepository.findByName("D5_NOT_EXISTING_CATEGORY");

        // 确认没有结果
        assertTrue(missing.isEmpty());
        }

}
