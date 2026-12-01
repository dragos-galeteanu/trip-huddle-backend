package com.triphuddle.api.chat.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.chat.AssistantRequestedContract;
import com.triphuddle.amqp.chat.AssistantRequestedEvent;
import com.triphuddle.amqp.destination.AssistantRepliedEvent;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.amqp.notification.SendPushRequest;
import com.triphuddle.api.chat.dto.ChatEvent;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.dto.MessageResponse;
import com.triphuddle.api.chat.entity.AssistantInfo;
import com.triphuddle.api.chat.entity.AssistantStatus;
import com.triphuddle.api.chat.entity.ChatMessage;
import com.triphuddle.api.chat.entity.MessageKind;
import com.triphuddle.api.chat.job.AssistantTimeoutJob;
import com.triphuddle.api.chat.messaging.AssistantEventListener;
import com.triphuddle.api.chat.messaging.TripEventListener;
import com.triphuddle.testsupport.security.Caller;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CHT-12: Huddle AI in group chats: asking posts a placeholder and sends the question with the chat's recent
 * messages; the answer fills it in, or it fails after its timeout. api-destination is answered by hand. CHT-16: the
 * message shows what became of its proposal, and each user's allowance for the day.
 */
class AssistantIT extends ChatApiSupport {

    @Autowired AssistantEventListener assistantEvents;
    @Autowired AssistantTimeoutJob timeoutJob;
    @Autowired TripEventListener tripEvents;

    TripActivityEvent proposalEvent(UUID proposalId, TripActivityType type, UUID actor) {
        return new TripActivityEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null, actor,
                List.of(actor == null ? UUID.randomUUID() : actor), type, proposalId,
                Map.of("proposalType", "REPLACE_DAY"), Instant.now());
    }

    ResultActions ask(UUID chat, UUID user, String body, UUID planId) throws Exception {
        Map<String, Object> assistant = new HashMap<>();
        assistant.put("planId", planId);
        assistant.put("languageCode", "pt");
        return sendMessage(chat, Caller.CUSTOMER, user, Map.of("clientMessageId", UUID.randomUUID().toString(),
                "body", body, "assistant", assistant));
    }

    AssistantRequestedEvent requested() {
        List<AssistantRequestedEvent> all = published.published().stream()
                .filter(p -> AssistantRequestedContract.ASSISTANT_REQUESTED_QUEUE_NAME.equals(p.routingKey()))
                .map(p -> (AssistantRequestedEvent) p.payload()).toList();
        assertThat(all).isNotEmpty();
        return all.get(all.size() - 1);
    }

    ChatMessage placeholder(UUID requestId) {
        return mongo.findOne(new Query(Criteria.where("assistant.requestId").is(requestId)), ChatMessage.class);
    }

    @Test
    void asking_posts_a_placeholder_and_sends_the_question_with_the_chats_recent_messages() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID cid = user();
        UUID chat = conversationOfGroup(group(ana, bob, cid));
        say(chat, bob, "Saturday is too much walking " + "x".repeat(1200));
        say(chat, cid, "I'd rather eat");
        call(post(BLOCKS), Caller.CUSTOMER, ana, Map.of("userId", cid)).andExpect(status().is2xxSuccessful());
        UUID planId = UUID.randomUUID();
        broker.reset();

        JsonNode mine = body(ask(chat, ana, "@Huddle AI make Saturday calmer", planId)
                .andExpect(status().isCreated()));

        AssistantRequestedEvent event = requested();
        assertThat(event.requesterId()).isEqualTo(ana);
        assertThat(event.planId()).isEqualTo(planId);
        assertThat(event.prompt()).isEqualTo("@Huddle AI make Saturday calmer");
        assertThat(event.languageCode()).isEqualTo("pt");
        assertThat(event.groupId()).isNotNull();
        assertThat(event.recentMessages()).as("not the blocked member's").singleElement().satisfies(message -> {
            assertThat(message.authorId()).isEqualTo(bob);
            assertThat(message.body()).hasSize(1000);
        });
        List<ChatEvent> created = broker.to(bob, ChatEventType.MESSAGE_CREATED);
        assertThat(created).hasSize(2);
        MessageResponse placeholder = (MessageResponse) created.get(1).payload();
        assertThat(placeholder.kind()).isEqualTo(MessageKind.ASSISTANT);
        assertThat(placeholder.senderId()).isNull();
        assertThat(placeholder.replyToMessageId()).isEqualTo(mine.get("id").asText());
        assertThat(placeholder.assistant().getStatus().name()).isEqualTo("PENDING");
        assertThat(placeholder.assistant().getRequestedBy()).isEqualTo(ana);
    }

    @Test
    void only_group_chats_ask_one_question_at_a_time_and_each_user_has_a_daily_limit() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID chat = conversationOfGroup(group(ana, bob));
        UUID privateChat = privateChat(ana, bob);

        ask(privateChat, ana, "@Huddle AI hi", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ASSISTANT_GROUP_CHATS_ONLY"));
        sendMessage(chat, Caller.CUSTOMER, ana, Map.of("clientMessageId", "c-1", "assistant", Map.of()))
                .andExpect(status().isUnprocessableEntity());
        ask(chat, ana, "@Huddle AI hi", null).andExpect(status().isCreated());
        ask(chat, bob, "@Huddle AI and me?", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ASSISTANT_BUSY"));

        UUID otherChat = conversationOfGroup(group(ana));
        for (int i = 0; i < 19; i++) {
            ChatMessage earlier = new ChatMessage();
            earlier.setConversationId(UUID.randomUUID());
            earlier.setKind(MessageKind.ASSISTANT);
            earlier.setClientMessageId("assistant:" + UUID.randomUUID());
            earlier.setAssistant(new AssistantInfo(UUID.randomUUID(),
                    AssistantStatus.READY, null, ana, null, null, null, null));
            mongo.save(earlier);
        }
        ask(otherChat, ana, "@Huddle AI once more", null).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ASSISTANT_DAILY_LIMIT"));
    }

    @Test
    void the_answer_fills_the_placeholder_once_reaches_everyone_and_buzzes_who_hasnt_muted() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID cid = user();
        UUID chat = conversationOfGroup(group(ana, bob, cid));
        call(put(CONVERSATIONS + "/" + chat + "/mute"), Caller.CUSTOMER, cid, Map.of("isMuted", true));
        ask(chat, ana, "@Huddle AI calmer Saturday?", null);
        UUID requestId = requested().requestId();
        UUID proposalId = UUID.randomUUID();
        broker.reset();
        published.reset();

        AssistantRepliedEvent reply = new AssistantRepliedEvent(requestId, chat, "READY", "Try the tile museum",
                proposalId, "Calmer day", null);
        assistantEvents.onReplied(reply);
        assistantEvents.onReplied(reply);

        ChatMessage answered = placeholder(requestId);
        assertThat(answered.getBody()).isEqualTo("Try the tile museum");
        assertThat(answered.getAssistant().getProposalId()).isEqualTo(proposalId);
        assertThat(answered.getAssistant().getProposalSummary()).isEqualTo("Calmer day");
        assertThat(broker.to(bob, ChatEventType.MESSAGE_UPDATED)).as("once").hasSize(1);
        assertThat(published.published()).extracting(p -> p.payload()).filteredOn(SendPushRequest.class::isInstance)
                .singleElement().satisfies(p -> {
                    SendPushRequest push = (SendPushRequest) p;
                    assertThat(push.recipientUserIds()).containsExactlyInAnyOrder(ana, bob);
                    assertThat(push.body()).isEqualTo("Huddle AI: Try the tile museum");
                    assertThat(push.data()).containsEntry("type", "ASSISTANT_REPLY");
                });
        assertThat(jdbc.queryForObject("select unread_count from conversation_participants where user_id = ?",
                Integer.class, ana)).as("an answer is unread for the asker too").isPositive();
        ask(chat, bob, "@Huddle AI and now?", null).andExpect(status().isCreated());
    }

    @Test
    void an_unavailable_answer_says_why_and_a_late_one_after_the_timeout_is_ignored() throws Exception {
        UUID ana = user();
        UUID chat = conversationOfGroup(group(ana));
        ask(chat, ana, "@Huddle AI hi", null);
        UUID refused = requested().requestId();
        assistantEvents.onReplied(new AssistantRepliedEvent(refused, chat, "UNAVAILABLE", null, null, null,
                "NO_LICENSE"));
        assertThat(placeholder(refused).getAssistant().getReason()).isEqualTo("NO_LICENSE");
        assertThat(placeholder(refused).getAssistant().getStatus().name()).isEqualTo("UNAVAILABLE");

        ask(chat, ana, "@Huddle AI again", null);
        UUID late = requested().requestId();
        ObjectId id = placeholder(late).getId();
        mongo.updateFirst(new Query(Criteria.where("_id").is(id)),
                new Update().set("createdAt", Instant.now().minus(Duration.ofMinutes(6))), ChatMessage.class);
        broker.reset();

        timeoutJob.run();
        assistantEvents.onReplied(new AssistantRepliedEvent(late, chat, "READY", "Too late", null, null, null));

        ChatMessage timedOut = placeholder(late);
        assertThat(timedOut.getAssistant().getStatus().name()).isEqualTo("FAILED");
        assertThat(timedOut.getAssistant().getReason()).isEqualTo("TIMEOUT");
        assertThat(timedOut.getBody()).isNull();
        assertThat(broker.to(ana, ChatEventType.MESSAGE_UPDATED)).hasSize(1);
        assistantEvents.onReplied(new AssistantRepliedEvent(UUID.randomUUID(), chat, "PENDING", null, null, null,
                null));
    }

    @Test
    void nobody_edits_huddle_ais_messages_and_a_group_admin_deletes_them() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID chat = conversationOfGroup(group(ana, bob));
        ask(chat, bob, "@Huddle AI hi", null);
        String messageId = placeholder(requested().requestId()).getId().toHexString();

        call(patch(MESSAGES + "/" + messageId), Caller.CUSTOMER, bob, Map.of("body", "Mine now"))
                .andExpect(status().isForbidden());
        call(delete(MESSAGES + "/" + messageId), Caller.CUSTOMER, bob).andExpect(status().isForbidden());
        call(delete(MESSAGES + "/" + messageId), Caller.CUSTOMER, ana).andExpect(status().isOk());
    }

    @Test
    void the_message_shows_its_proposals_status_once_decided_and_a_later_event_changes_nothing() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID chat = conversationOfGroup(group(ana, bob));
        ask(chat, ana, "@Huddle AI calmer Saturday?", null);
        UUID requestId = requested().requestId();
        UUID proposalId = UUID.randomUUID();
        assistantEvents.onReplied(new AssistantRepliedEvent(requestId, chat, "READY", "Try the tile museum",
                proposalId, "Calmer day", null));
        assertThat(placeholder(requestId).getAssistant().getProposalStatus()).isEqualTo("PROPOSED");
        broker.reset();

        tripEvents.onActivity(proposalEvent(proposalId, TripActivityType.PROPOSAL_APPLIED, bob));
        tripEvents.onActivity(proposalEvent(proposalId, TripActivityType.PROPOSAL_EXPIRED, null));
        tripEvents.onActivity(proposalEvent(UUID.randomUUID(), TripActivityType.PROPOSAL_REJECTED, bob));

        assertThat(placeholder(requestId).getAssistant().getProposalStatus()).as("applied stays applied")
                .isEqualTo("APPLIED");
        List<ChatEvent> updated = broker.to(ana, ChatEventType.MESSAGE_UPDATED);
        assertThat(updated).as("once, to the chat").singleElement().satisfies(event -> {
            assertThat(event.conversationId()).isEqualTo(chat);
            assertThat(((MessageResponse) event.payload()).assistant().getProposalStatus()).isEqualTo("APPLIED");
        });
        ask(chat, bob, "@Huddle AI anything else?", null);
        UUID talkOnly = requested().requestId();
        assistantEvents.onReplied(new AssistantRepliedEvent(talkOnly, chat, "READY", "Enjoy", null, null, null));
        assertThat(placeholder(talkOnly).getAssistant().getProposalStatus()).as("no proposal, no status").isNull();
    }

    @Test
    void each_user_sees_how_many_questions_are_left_today_and_when_they_come_back() throws Exception {
        UUID ana = user();
        UUID chat = conversationOfGroup(group(ana));
        ask(chat, ana, "@Huddle AI hi", null);

        JsonNode allowance = body(call(get("/api/v1/chats/assistant/allowance"), Caller.CUSTOMER, ana)
                .andExpect(status().isOk()));

        assertThat(allowance.get("limit").asInt()).isEqualTo(20);
        assertThat(allowance.get("used").asInt()).isEqualTo(1);
        assertThat(Instant.parse(allowance.get("resetsAt").asText())).isEqualTo(LocalDate.now(ZoneOffset.UTC)
                .plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
        assertThat(body(call(get("/api/v1/chats/assistant/allowance"), Caller.CUSTOMER, user()))
                .get("used").asInt()).isZero();
    }
}
