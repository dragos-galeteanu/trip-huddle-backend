package com.triphuddle.api.expense.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.group.GroupMembershipCreatedEvent;
import com.triphuddle.amqp.platform.CurrencyCreatedEvent;
import com.triphuddle.api.expense.messaging.CopyEventListener;
import com.triphuddle.testsupport.IntegrationTest;
import com.triphuddle.testsupport.messaging.RecordingMessageProducer;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What api-expense's integration tests share: Postgres in a container, RabbitMQ replaced by a recorder, a clock
 * tests can move, and a group's trip with three members and two currencies, seeded the way other services announce
 * them.
 */
@IntegrationTest
@Import(ExpenseApiSupport.Clocks.class)
abstract class ExpenseApiSupport {

    static final String EXPENSES = "/api/v1/expenses";

    @TestConfiguration(proxyBeanMethods = false)
    static class Clocks {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired RecordingMessageProducer published;
    @Autowired MutableClock clock;
    @Autowired CopyEventListener copies;

    UUID groupId;
    UUID admin;
    UUID ana;
    UUID bob;
    UUID plan;
    UUID anaMembership;

    @BeforeEach
    void aGroupTripWithThreeTravellers() {
        published.reset();
        clock.reset();
        groupId = UUID.randomUUID();
        admin = UUID.randomUUID();
        ana = UUID.randomUUID();
        bob = UUID.randomUUID();
        plan = UUID.randomUUID();
        copies.onMembershipCreated(new GroupMembershipCreatedEvent(UUID.randomUUID(), groupId, admin, "ADMIN"));
        anaMembership = UUID.randomUUID();
        copies.onMembershipCreated(new GroupMembershipCreatedEvent(anaMembership, groupId, ana, "MEMBER"));
        copies.onMembershipCreated(new GroupMembershipCreatedEvent(UUID.randomUUID(), groupId, bob, "MEMBER"));
        copies.onPlanChanged(new TripPlanChangedEvent(plan, "GROUP", groupId, groupId, "Lisbon",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3), List.of(admin, ana, bob), true, Instant.now()));
        copies.onCurrencyCreated(new CurrencyCreatedEvent(UUID.randomUUID(), "eur"));
        copies.onCurrencyCreated(new CurrencyCreatedEvent(UUID.randomUUID(), "RON"));
    }

    @AfterEach
    void deleteEverything() {
        jdbc.execute("truncate expense_shares, expenses, expense_settlements, expense_reminders, expense_trip_plans, "
                + "expense_group_members, expense_currencies cascade");
    }

    Map<String, Object> expense(UUID paidBy, long amount, String currency, String splitType,
                                List<Map<String, Object>> shares) {
        Map<String, Object> request = new HashMap<>();
        request.put("title", "Dinner");
        request.put("category", "FOOD");
        request.put("amountMinor", amount);
        request.put("currency", currency);
        request.put("spentOn", "2026-07-01");
        request.put("paidBy", paidBy);
        request.put("splitType", splitType);
        request.put("shares", shares);
        request.put("note", "Fado night");
        request.put("clientRequestId", UUID.randomUUID());
        return request;
    }

    static List<Map<String, Object>> equally(UUID... users) {
        return Arrays.stream(users).map(user -> Map.<String, Object>of("userId", user)).toList();
    }

    ResultActions call(MockHttpServletRequestBuilder request, Caller caller, UUID userId, Object body)
            throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request.with(caller.request(userId)));
    }

    ResultActions call(MockHttpServletRequestBuilder request, UUID userId, Object body) throws Exception {
        return call(request, Caller.CUSTOMER, userId, body);
    }

    JsonNode body(ResultActions actions) throws Exception {
        String content = actions.andReturn().getResponse().getContentAsString();
        return content.isEmpty() ? json.nullNode() : json.readTree(content);
    }
}
