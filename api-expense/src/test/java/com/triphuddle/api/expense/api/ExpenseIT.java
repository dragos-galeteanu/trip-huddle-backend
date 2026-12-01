package com.triphuddle.api.expense.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.destination.TripPlanDeletedEvent;
import com.triphuddle.amqp.expense.ExpenseChangeType;
import com.triphuddle.amqp.expense.ExpenseChangedContract;
import com.triphuddle.amqp.expense.ExpenseChangedEvent;
import com.triphuddle.amqp.expense.ExpenseReminderRequestedContract;
import com.triphuddle.amqp.expense.ExpenseReminderRequestedEvent;
import com.triphuddle.amqp.group.GroupDeletedEvent;
import com.triphuddle.amqp.group.GroupDisabledEvent;
import com.triphuddle.amqp.group.GroupMembershipCreatedEvent;
import com.triphuddle.amqp.group.GroupMembershipDeletedEvent;
import com.triphuddle.amqp.group.GroupMembershipDisabledEvent;
import com.triphuddle.amqp.group.GroupMembershipUpdatedEvent;
import com.triphuddle.amqp.notification.SendPushRequest;
import com.triphuddle.amqp.platform.CurrencyCreatedEvent;
import com.triphuddle.amqp.platform.CurrencyDeletedEvent;
import com.triphuddle.amqp.platform.CurrencyDisabledEvent;
import com.triphuddle.amqp.user.UserDeletedEvent;
import com.triphuddle.api.expense.job.RetentionJob;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.DisplayNameGeneration;
import org.junit.jupiter.api.DisplayNameGenerator;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * EXP-1 to EXP-6 over HTTP: recording and splitting expenses, balances per currency, who may write, idempotent
 * creates, settlements capped at the debt, reminders, deleted users, and the copies the service keeps.
 */
@DisplayNameGeneration(DisplayNameGenerator.ReplaceUnderscores.class)
class ExpenseIT extends ExpenseApiSupport {

    @Autowired RetentionJob retentionJob;

    String expensesOf(UUID planId) {
        return EXPENSES + "/plans/" + planId + "/expenses";
    }

    UUID record(UUID caller, Map<String, Object> request) throws Exception {
        return UUID.fromString(body(call(post(expensesOf(plan)), caller, request).andExpect(status().isCreated()))
                .get("id").asText());
    }

    List<ExpenseChangedEvent> changes() {
        return published.published().stream()
                .filter(p -> ExpenseChangedContract.EXPENSE_CHANGED_EXCHANGE_NAME.equals(p.exchange()))
                .map(p -> (ExpenseChangedEvent) p.payload()).toList();
    }

    // Not findValuesAsText: each share has an amountMinor too.
    static List<Long> amounts(JsonNode expenses) {
        List<Long> amounts = new ArrayList<>();
        expenses.forEach(expense -> amounts.add(expense.get("amountMinor").asLong()));
        return amounts;
    }

    long net(JsonNode balances, String currency, UUID user) {
        for (JsonNode entry : balances.get("perCurrency")) {
            if (entry.get("currency").asText().equals(currency)) {
                for (JsonNode balance : entry.get("perUser")) {
                    if (balance.get("userId").asText().equals(user.toString())) {
                        return balance.get("net").asLong();
                    }
                }
            }
        }
        return 0;
    }

    JsonNode balances(UUID caller) throws Exception {
        return body(call(get(EXPENSES + "/plans/" + plan + "/balances"), caller, null).andExpect(status().isOk()));
    }

    Map<String, Object> settlement(UUID from, UUID to, long amount, String currency) {
        Map<String, Object> request = new HashMap<>();
        request.put("fromUserId", from);
        request.put("toUserId", to);
        request.put("amountMinor", amount);
        request.put("currency", currency);
        request.put("settledOn", "2026-07-05");
        request.put("note", "Cash");
        request.put("clientRequestId", UUID.randomUUID());
        return request;
    }

    @Nested
    class Recording {

        @Test
        void a_traveller_records_an_expense_split_exactly_once_however_often_it_is_sent() throws Exception {
            Map<String, Object> dinner = expense(ana, 10000, "eur", "EQUAL", equally(admin, ana, bob));

            JsonNode first = body(call(post(expensesOf(plan)), ana, dinner).andExpect(status().isCreated()));
            JsonNode again = body(call(post(expensesOf(plan)), ana, dinner).andExpect(status().isCreated()));

            assertThat(again.get("id")).isEqualTo(first.get("id"));
            assertThat(first.get("currency").asText()).isEqualTo("EUR");
            assertThat(first.get("shares").findValuesAsText("amountMinor").stream().mapToLong(Long::parseLong).sum())
                    .isEqualTo(10000);
            assertThat(first.get("note").asText()).isEqualTo("Fado night");
            assertThat(changes()).singleElement().satisfies(change -> {
                assertThat(change.type()).isEqualTo(ExpenseChangeType.EXPENSE_CREATED);
                assertThat(change.actorUserId()).isEqualTo(ana);
                assertThat(change.groupId()).isEqualTo(groupId);
                assertThat(change.travellerUserIds()).containsExactlyInAnyOrder(admin, ana, bob);
                assertThat(change.title()).isEqualTo("Dinner");
                assertThat(change.amountMinor()).isEqualTo(10000);
            });
            JsonNode read = body(call(get(EXPENSES + "/" + first.get("id").asText()), bob, null)
                    .andExpect(status().isOk()));
            assertThat(read.get("splitType").asText()).isEqualTo("EQUAL");
        }

        @Test
        void only_travellers_in_active_currencies_with_parts_that_fit_are_recorded() throws Exception {
            UUID outsider = UUID.randomUUID();
            copies.onCurrencyDisabled(new CurrencyDisabledEvent(UUID.randomUUID(), "USD"));

            call(post(expensesOf(plan)), outsider, expense(outsider, 100, "EUR", "EQUAL", equally(outsider)))
                    .andExpect(status().isForbidden());
            call(post(expensesOf(plan)), ana, expense(ana, 100, "USD", "EQUAL", equally(ana)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("CURRENCY_NOT_ACTIVE"));
            call(post(expensesOf(plan)), ana, expense(outsider, 100, "EUR", "EQUAL", equally(ana)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("NOT_A_TRAVELLER"));
            call(post(expensesOf(plan)), ana, expense(ana, 100, "EUR", "EQUAL", equally(ana, outsider)))
                    .andExpect(status().isUnprocessableEntity());
            call(post(expensesOf(plan)), ana, expense(ana, 100, "EUR", "EXACT", List.of(
                    Map.of("userId", ana, "amountMinor", 60), Map.of("userId", bob, "amountMinor", 30))))
                    .andExpect(status().isUnprocessableEntity());
            Map<String, Object> noRequestId = expense(ana, 100, "EUR", "EQUAL", equally(ana));
            noRequestId.remove("clientRequestId");
            call(post(expensesOf(plan)), ana, noRequestId).andExpect(status().isUnprocessableEntity());
            call(post(expensesOf(plan)), ana, expense(ana, 0, "EUR", "EQUAL", equally(ana)))
                    .andExpect(status().isBadRequest());
            call(post(expensesOf(UUID.randomUUID())), ana, expense(ana, 100, "EUR", "EQUAL", equally(ana)))
                    .andExpect(status().isForbidden());
            assertThat(changes()).isEmpty();
        }

        @Test
        void the_creator_the_payer_or_a_group_admin_change_or_delete_an_expense_and_others_only_read()
                throws Exception {
            UUID taxi = record(ana, expense(bob, 3000, "EUR", "SHARES", List.of(
                    Map.of("userId", ana, "weight", 1), Map.of("userId", bob, "weight", 2))));
            UUID other = record(bob, expense(bob, 500, "EUR", "EQUAL", equally(bob)));
            Map<String, Object> change = expense(bob, 4000, "EUR", "PERCENT", List.of(
                    Map.of("userId", ana, "weight", 25), Map.of("userId", bob, "weight", 75)));

            call(put(EXPENSES + "/" + other), ana, change).andExpect(status().isForbidden());
            call(put(EXPENSES + "/" + taxi), ana, change).andExpect(status().isOk())
                    .andExpect(jsonPath("$.amountMinor").value(4000))
                    .andExpect(jsonPath("$.shares[0].weight").isNumber());
            call(put(EXPENSES + "/" + taxi), bob, change).andExpect(status().isOk());
            call(delete(EXPENSES + "/" + other), admin, null).andExpect(status().isNoContent());
            // Gone: the policy finds nothing to allow, so a traveller is refused before the service could say so.
            call(get(EXPENSES + "/" + other), ana, null).andExpect(status().isForbidden());
            call(get(EXPENSES + "/" + other), Caller.SUPPORT, UUID.randomUUID(), null).andExpect(status().isNotFound());
            call(get(EXPENSES + "/" + taxi), Caller.INSPECTOR, UUID.randomUUID(), null).andExpect(status().isOk());
            call(get(EXPENSES + "/" + taxi), UUID.randomUUID(), null).andExpect(status().isForbidden());

            assertThat(changes()).extracting(ExpenseChangedEvent::type).containsExactly(
                    ExpenseChangeType.EXPENSE_CREATED, ExpenseChangeType.EXPENSE_CREATED,
                    ExpenseChangeType.EXPENSE_UPDATED, ExpenseChangeType.EXPENSE_UPDATED,
                    ExpenseChangeType.EXPENSE_DELETED);
        }

        @Test
        void a_trips_expenses_are_listed_newest_first_in_pages() throws Exception {
            for (int i = 0; i < 3; i++) {
                record(ana, expense(ana, 100 + i, "EUR", "EQUAL", equally(ana)));
            }

            JsonNode first = body(call(get(expensesOf(plan) + "?limit=2"), bob, null).andExpect(status().isOk()));
            assertThat(amounts(first.get("data"))).containsExactly(102L, 101L);
            JsonNode next = body(call(get(expensesOf(plan) + "?limit=2&cursor=" + first.get("nextCursor").asText()),
                    bob, null));
            assertThat(amounts(next.get("data"))).containsExactly(100L);
        }
    }

    @Nested
    class Balancing_and_settling {

        @Test
        void balances_are_kept_per_currency_with_the_transfers_that_settle_them() throws Exception {
            record(ana, expense(ana, 9000, "EUR", "EQUAL", equally(admin, ana, bob)));
            record(bob, expense(bob, 2000, "RON", "EQUAL", equally(ana, bob)));

            JsonNode balances = balances(admin);

            assertThat(balances.get("perCurrency").findValuesAsText("currency")).containsExactly("EUR", "RON");
            assertThat(net(balances, "EUR", ana)).isEqualTo(6000);
            assertThat(net(balances, "EUR", bob)).isEqualTo(-3000);
            assertThat(net(balances, "RON", ana)).isEqualTo(-1000);
            assertThat(balances.get("perCurrency").get(0).get("suggestedTransfers")).hasSize(2);
            assertThat(balances.get("perCurrency").get(0).get("total").asLong()).isEqualTo(9000);
        }

        @Test
        void a_settlement_is_capped_at_the_debt_recorded_once_and_only_by_the_two_or_an_admin() throws Exception {
            record(ana, expense(ana, 9000, "EUR", "EQUAL", equally(admin, ana, bob)));
            String settle = EXPENSES + "/plans/" + plan + "/settlements";

            call(post(settle), bob, settlement(bob, ana, 3001, "EUR")).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("SETTLEMENT_TOO_LARGE"));
            call(post(settle), bob, settlement(bob, ana, 100, "RON")).andExpect(status().isUnprocessableEntity());
            call(post(settle), bob, settlement(bob, bob, 100, "EUR")).andExpect(status().isUnprocessableEntity());
            call(post(settle), bob, settlement(admin, ana, 100, "EUR")).andExpect(status().isForbidden());
            Map<String, Object> paid = settlement(bob, ana, 3000, "EUR");
            JsonNode first = body(call(post(settle), bob, paid).andExpect(status().isCreated()));
            JsonNode again = body(call(post(settle), bob, paid).andExpect(status().isCreated()));
            assertThat(again.get("id")).isEqualTo(first.get("id"));
            call(post(settle), admin, settlement(admin, ana, 3000, "EUR")).andExpect(status().isCreated());

            JsonNode balances = balances(ana);
            assertThat(net(balances, "EUR", ana)).isZero();
            assertThat(balances.get("perCurrency").get(0).get("suggestedTransfers")).isEmpty();
            assertThat(body(call(get(settle), ana, null)).findValuesAsText("note")).containsExactly("Cash", "Cash");

            call(delete(EXPENSES + "/settlements/" + first.get("id").asText()), ana, null)
                    .andExpect(status().isForbidden());
            call(delete(EXPENSES + "/settlements/" + first.get("id").asText()), bob, null)
                    .andExpect(status().isNoContent());
            assertThat(net(balances(ana), "EUR", bob)).isEqualTo(-3000);
            assertThat(changes()).extracting(ExpenseChangedEvent::type).contains(
                    ExpenseChangeType.SETTLEMENT_RECORDED, ExpenseChangeType.SETTLEMENT_DELETED);
        }

        @Test
        void two_settlements_at_once_cant_both_pay_the_same_debt() throws Exception {
            record(ana, expense(ana, 6000, "EUR", "EQUAL", equally(ana, bob)));
            String settle = EXPENSES + "/plans/" + plan + "/settlements";
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                List<Callable<Integer>> both = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    both.add(() -> call(post(settle), bob, settlement(bob, ana, 3000, "EUR")).andReturn()
                            .getResponse().getStatus());
                }
                List<Integer> statuses = new ArrayList<>();
                for (Future<Integer> result : pool.invokeAll(both)) {
                    statuses.add(result.get());
                }
                assertThat(statuses).containsExactlyInAnyOrder(201, 422);
            } finally {
                pool.shutdown();
            }
        }

        @Test
        void a_creditor_reminds_a_debtor_once_a_day_by_email_and_push() throws Exception {
            record(ana, expense(ana, 9000, "EUR", "EQUAL", equally(admin, ana, bob)));
            String remind = EXPENSES + "/plans/" + plan + "/reminders";

            call(post(remind), ana, Map.of("userId", bob)).andExpect(status().isAccepted());
            assertThat(published.published()).anySatisfy(sent -> {
                assertThat(sent.routingKey())
                        .isEqualTo(ExpenseReminderRequestedContract.EXPENSE_REMINDER_REQUESTED_QUEUE_NAME);
                ExpenseReminderRequestedEvent event = (ExpenseReminderRequestedEvent) sent.payload();
                assertThat(event.amount()).isEqualTo("30.00 EUR");
                assertThat(event.fromUserId()).isEqualTo(ana);
                assertThat(event.planTitle()).isEqualTo("Lisbon");
            });
            assertThat(published.published()).anySatisfy(sent -> assertThat(sent.payload())
                    .isInstanceOfSatisfying(SendPushRequest.class,
                            push -> assertThat(push.recipientUserIds()).containsExactly(bob)));

            call(post(remind), ana, Map.of("userId", bob)).andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("REMINDER_TOO_SOON"));
            call(post(remind), bob, Map.of("userId", ana)).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("NOTHING_OWED"));
            call(post(remind), ana, Map.of("userId", ana)).andExpect(status().isUnprocessableEntity());
            call(post(remind), ana, Map.of("userId", admin, "currency", "RON"))
                    .andExpect(status().isUnprocessableEntity());
            clock.advance(Duration.ofHours(25));
            call(post(remind), ana, Map.of("userId", bob, "currency", "EUR")).andExpect(status().isAccepted());
        }

        @Test
        void each_user_sees_where_they_stand_on_every_trip() throws Exception {
            record(ana, expense(ana, 9000, "EUR", "EQUAL", equally(admin, ana, bob)));
            record(ana, expense(bob, 400, "RON", "EQUAL", equally(ana, bob)));

            JsonNode summary = body(call(get(EXPENSES + "/me/summary"), ana, null).andExpect(status().isOk()));

            assertThat(summary).hasSize(2);
            assertThat(summary.findValuesAsText("planTitle")).containsOnly("Lisbon");
            assertThat(summary.findValuesAsText("net")).containsExactlyInAnyOrder("6000", "-200");
            assertThat(body(call(get(EXPENSES + "/me/summary"), UUID.randomUUID(), null))).isEmpty();
        }
    }

    @Nested
    class Leaving_closing_and_forgetting {

        @Test
        void someone_who_left_still_reads_and_settles_but_isnt_added_to_new_expenses() throws Exception {
            record(ana, expense(ana, 6000, "EUR", "EQUAL", equally(ana, bob)));
            UUID bobMembership = UUID.randomUUID();
            copies.onMembershipUpdated(new GroupMembershipUpdatedEvent(bobMembership, groupId, bob, "MEMBER"));
            jdbc.update("delete from expense_group_members where user_id = ? and membership_id <> ?", bob,
                    bobMembership);
            copies.onMembershipDeleted(new GroupMembershipDeletedEvent(bobMembership, groupId, bob, "MEMBER"));

            call(get(expensesOf(plan)), bob, null).andExpect(status().isOk());
            call(post(EXPENSES + "/plans/" + plan + "/settlements"), bob, settlement(bob, ana, 3000, "EUR"))
                    .andExpect(status().isCreated());
            call(post(expensesOf(plan)), bob, expense(bob, 100, "EUR", "EQUAL", equally(bob)))
                    .andExpect(status().isForbidden());
            call(post(expensesOf(plan)), ana, expense(ana, 100, "EUR", "EQUAL", equally(ana, bob)))
                    .andExpect(status().isUnprocessableEntity());
            copies.onMembershipDisabled(new GroupMembershipDisabledEvent(anaMembership, groupId, ana, "MEMBER"));
            // Still involved in the trip's expenses.
            call(get(expensesOf(plan)), ana, null).andExpect(status().isOk());
        }

        @Test
        void a_closed_group_or_a_deleted_plan_makes_expenses_read_only_and_a_year_on_they_go() throws Exception {
            UUID dinner = record(ana, expense(ana, 600, "EUR", "EQUAL", equally(ana, bob)));

            copies.onGroupDisabled(new GroupDisabledEvent(groupId, "Lisbon trip"));
            copies.onGroupDeleted(new GroupDeletedEvent(groupId, "Lisbon trip"));

            call(post(expensesOf(plan)), ana, expense(ana, 100, "EUR", "EQUAL", equally(ana)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("PLAN_READ_ONLY"));
            call(delete(EXPENSES + "/" + dinner), ana, null).andExpect(status().isUnprocessableEntity());
            call(get(expensesOf(plan)), bob, null).andExpect(status().isOk());

            clock.advance(Duration.ofDays(366));
            retentionJob.run();
            retentionJob.run();
            call(get(expensesOf(plan)), Caller.SUPPORT, UUID.randomUUID(), null).andExpect(status().isNotFound());
            assertThat(jdbc.queryForObject("select count(*) from expenses", Integer.class)).isZero();

            UUID otherPlan = UUID.randomUUID();
            UUID ownGroup = UUID.randomUUID();
            copies.onMembershipCreated(new GroupMembershipCreatedEvent(UUID.randomUUID(),
                    ownGroup, ana, "ADMIN"));
            copies.onPlanChanged(new TripPlanChangedEvent(otherPlan, "GROUP", ownGroup, ownGroup, "Porto",
                    LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 2), List.of(ana), true, Instant.now()));
            copies.onPlanDeleted(new TripPlanDeletedEvent(otherPlan, ownGroup, Instant.now().plusSeconds(1)));
            call(post(expensesOf(otherPlan)), ana, expense(ana, 100, "EUR", "EQUAL", equally(ana)))
                    .andExpect(status().isUnprocessableEntity());
        }

        @Test
        void a_deleted_users_notes_go_but_their_amounts_stay() throws Exception {
            UUID dinner = record(ana, expense(ana, 6000, "EUR", "EQUAL", equally(ana, bob)));
            call(post(EXPENSES + "/plans/" + plan + "/settlements"), ana, settlement(bob, ana, 1000, "EUR"))
                    .andExpect(status().isCreated());

            copies.onUserDeleted(new UserDeletedEvent(ana));

            JsonNode read = body(call(get(EXPENSES + "/" + dinner), bob, null));
            assertThat(read.get("note").isNull()).isTrue();
            assertThat(read.get("amountMinor").asLong()).isEqualTo(6000);
            assertThat(body(call(get(EXPENSES + "/plans/" + plan + "/settlements"), bob, null)).get(0).get("note")
                    .isNull()).isTrue();
            assertThat(net(balances(bob), "EUR", bob)).isEqualTo(-2000);
        }
    }

    @Nested
    class Copies {

        @Test
        void the_latest_plan_change_wins_and_a_deletion_heard_first_stops_a_late_creation() throws Exception {
            copies.onPlanChanged(new TripPlanChangedEvent(plan, "GROUP", groupId, groupId, "Old title",
                    LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3), List.of(), false,
                    Instant.now().minusSeconds(3600)));
            copies.onPlanChanged(new TripPlanChangedEvent(plan, "GROUP", groupId, groupId, "Lisbon and Sintra",
                    LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3), List.of(), false,
                    Instant.now().plusSeconds(60)));
            assertThat(jdbc.queryForObject("select title from expense_trip_plans where plan_id = ?", String.class,
                    plan)).isEqualTo("Lisbon and Sintra");

            UUID gone = UUID.randomUUID();
            copies.onPlanDeleted(new TripPlanDeletedEvent(gone, null, Instant.now()));
            copies.onPlanChanged(new TripPlanChangedEvent(gone, "USER", ana, null, "Late",
                    LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3), List.of(ana), true,
                    Instant.now().minusSeconds(60)));
            call(get(expensesOf(gone)), Caller.SUPPORT, UUID.randomUUID(), null).andExpect(status().isNotFound());
        }

        @Test
        void a_users_own_trip_is_theirs_alone_and_a_promoted_member_becomes_an_admin() throws Exception {
            UUID solo = UUID.randomUUID();
            copies.onPlanChanged(new TripPlanChangedEvent(solo, "USER", ana, null, "Solo",
                    LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3), List.of(ana), true, Instant.now()));
            call(post(expensesOf(solo)), ana, expense(ana, 100, "EUR", "EQUAL", equally(ana)))
                    .andExpect(status().isCreated());
            call(get(expensesOf(solo)), bob, null).andExpect(status().isForbidden());

            UUID bobsTaxi = record(bob, expense(bob, 100, "EUR", "EQUAL", equally(bob)));
            call(delete(EXPENSES + "/" + bobsTaxi), ana, null).andExpect(status().isForbidden());
            copies.onMembershipUpdated(new GroupMembershipUpdatedEvent(anaMembership, groupId, ana, "ADMIN"));
            call(delete(EXPENSES + "/" + bobsTaxi), ana, null).andExpect(status().isNoContent());
        }

        @Test
        void a_currency_comes_and_goes_and_a_deleted_one_doesnt_come_back() throws Exception {
            UUID usd = UUID.randomUUID();
            copies.onCurrencyCreated(new CurrencyCreatedEvent(usd, "usd"));
            call(post(expensesOf(plan)), ana, expense(ana, 100, "USD", "EQUAL", equally(ana)))
                    .andExpect(status().isCreated());
            copies.onCurrencyDeleted(new CurrencyDeletedEvent(usd, "USD"));
            copies.onCurrencyCreated(new CurrencyCreatedEvent(usd, "USD"));
            call(post(expensesOf(plan)), ana, expense(ana, 100, "USD", "EQUAL", equally(ana)))
                    .andExpect(status().isUnprocessableEntity());
        }
    }
}
