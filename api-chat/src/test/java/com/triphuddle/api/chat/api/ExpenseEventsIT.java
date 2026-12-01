package com.triphuddle.api.chat.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.expense.ExpenseChangeType;
import com.triphuddle.amqp.expense.ExpenseChangedEvent;
import com.triphuddle.amqp.notification.SendPushRequest;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.messaging.ExpenseEventListener;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * CHT-14: api-expense's changes reach a trip's travellers live, a new expense buzzes those who haven't muted the
 * group's chat, and expenses and settlements enter the activity feed.
 */
class ExpenseEventsIT extends ChatApiSupport {

    @Autowired ExpenseEventListener expenseEvents;

    ExpenseChangedEvent change(ExpenseChangeType type, UUID groupId, UUID actor, List<UUID> travellers) {
        return new ExpenseChangedEvent(UUID.randomUUID(), type, UUID.randomUUID(), groupId, actor, travellers,
                UUID.randomUUID(), type == ExpenseChangeType.EXPENSE_CREATED ? "Dinner" : null, 8450, "EUR",
                Instant.now());
    }

    @Test
    void every_change_reaches_the_travellers_and_a_new_expense_buzzes_who_hasnt_muted() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID cid = user();
        UUID groupId = group(ana, bob, cid);
        call(put(CONVERSATIONS + "/" + conversationOfGroup(groupId) + "/mute"), Caller.CUSTOMER, cid,
                Map.of("isMuted", true));
        published.reset();
        broker.reset();

        expenseEvents.onChanged(change(ExpenseChangeType.EXPENSE_CREATED, groupId, ana, List.of(ana, bob, cid)));
        expenseEvents.onChanged(change(ExpenseChangeType.EXPENSE_UPDATED, groupId, ana, List.of(ana, bob, cid)));
        expenseEvents.onChanged(change(ExpenseChangeType.SETTLEMENT_RECORDED, groupId, bob, List.of(ana, bob, cid)));

        assertThat(broker.to(cid, ChatEventType.EXPENSES_UPDATED)).hasSize(3);
        assertThat(published.published()).extracting(p -> p.payload()).filteredOn(SendPushRequest.class::isInstance)
                .singleElement().satisfies(p -> {
                    SendPushRequest push = (SendPushRequest) p;
                    assertThat(push.recipientUserIds()).containsExactly(bob);
                    assertThat(push.body()).isEqualTo("Dinner: 84.50 EUR");
                    assertThat(push.data()).containsEntry("type", "EXPENSE_CREATED");
                });
        JsonNode feed = body(call(get("/api/v1/chats/activity"), Caller.CUSTOMER, cid)).get("data");
        // Cid joined last, so of the joinings only their own is in their feed.
        assertThat(feed.findValuesAsText("type")).containsExactlyInAnyOrder("MEMBER_JOINED", "EXPENSE_ADDED",
                "SETTLEMENT_RECORDED");
    }

    @Test
    void a_users_own_trip_and_an_unknown_currency_still_work_without_a_push() {
        UUID ana = user();
        published.reset();

        ExpenseChangedEvent own = new ExpenseChangedEvent(UUID.randomUUID(), ExpenseChangeType.EXPENSE_CREATED,
                UUID.randomUUID(), null, ana, List.of(ana), UUID.randomUUID(), "Taxi", 5, "XYZ", null);
        expenseEvents.onChanged(own);

        assertThat(published.published()).isEmpty();
        assertThat(broker.to(ana, ChatEventType.EXPENSES_UPDATED)).hasSize(1);
    }
}
