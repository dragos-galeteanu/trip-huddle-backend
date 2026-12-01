package com.triphuddle.api.chat.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.dto.MessageResponse;
import com.triphuddle.api.chat.entity.ChatMessage;
import com.triphuddle.api.chat.job.PollCloseJob;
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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CHT-18: polls in group chats: one vote per member, changed or taken back, counts that always match the votes,
 * closing by hand or at its time, and the feed entry.
 */
class PollsIT extends ChatApiSupport {

    @Autowired PollCloseJob closeJob;

    ResultActions sendPoll(UUID chat, UUID user, List<String> options, boolean isMultipleChoice, Instant closesAt)
            throws Exception {
        Map<String, Object> poll = new HashMap<>();
        poll.put("question", "  Day 4: Sintra or Cascais?  ");
        poll.put("options", options);
        poll.put("isMultipleChoice", isMultipleChoice);
        poll.put("closesAt", closesAt);
        return sendMessage(chat, Caller.CUSTOMER, user, Map.of("clientMessageId", UUID.randomUUID().toString(),
                "poll", poll));
    }

    String poll(UUID chat, UUID user, boolean isMultipleChoice) throws Exception {
        return body(sendPoll(chat, user, List.of("Sintra", "Cascais", "Both"), isMultipleChoice, null)
                .andExpect(status().isCreated())).get("id").asText();
    }

    ResultActions vote(String poll, UUID user, String... optionIds) throws Exception {
        return call(post(MESSAGES + "/" + poll + "/poll-votes"), Caller.CUSTOMER, user,
                Map.of("optionIds", List.of(optionIds)));
    }

    JsonNode pollOf(String messageId, UUID reader) throws Exception {
        return body(call(get(MESSAGES + "/" + messageId), Caller.CUSTOMER, reader).andExpect(status().isOk()))
                .get("poll");
    }

    List<Integer> counts(JsonNode poll) {
        List<Integer> counts = new ArrayList<>();
        poll.get("options").forEach(option -> counts.add(option.get("voteCount").asInt()));
        return counts;
    }

    @Test
    void a_member_sends_a_poll_to_the_group_and_it_enters_the_feed() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID groupId = group(ana, bob);
        UUID chat = conversationOfGroup(groupId);
        broker.reset();

        JsonNode sent = body(sendPoll(chat, bob, List.of(" Sintra ", "Cascais"), false,
                Instant.now().plus(Duration.ofDays(2))).andExpect(status().isCreated()));

        assertThat(sent.get("kind").asText()).isEqualTo("POLL");
        assertThat(sent.get("body").asText()).isEqualTo("Day 4: Sintra or Cascais?");
        JsonNode poll = sent.get("poll");
        assertThat(poll.get("question").asText()).isEqualTo("Day 4: Sintra or Cascais?");
        assertThat(poll.get("options").findValuesAsText("id")).containsExactly("1", "2");
        assertThat(poll.get("options").findValuesAsText("label")).containsExactly("Sintra", "Cascais");
        assertThat(poll.get("isMultipleChoice").asBoolean()).isFalse();
        assertThat(poll.get("isClosed").asBoolean()).isFalse();
        assertThat(broker.to(ana, ChatEventType.MESSAGE_CREATED)).hasSize(1);
        JsonNode feed = body(call(get("/api/v1/chats/activity"), Caller.CUSTOMER, ana)).get("data");
        JsonNode entry = feed.get(0);
        assertThat(entry.get("type").asText()).as("the newest, after the members joining").isEqualTo("POLL_CREATED");
        assertThat(entry.get("groupId").asText()).isEqualTo(groupId.toString());
        assertThat(entry.get("actorUserId").asText()).isEqualTo(bob.toString());
        assertThat(entry.get("params").get("question").asText()).isEqualTo("Day 4: Sintra or Cascais?");
        assertThat(entry.get("params").get("messageId").asText()).isEqualTo(sent.get("id").asText());
        call(patch(MESSAGES + "/" + sent.get("id").asText()), Caller.CUSTOMER, bob, Map.of("body", "Other"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void polls_are_for_group_chats_with_two_to_six_different_options_closing_within_two_weeks() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID chat = conversationOfGroup(group(ana, bob));
        UUID privateChat = privateChat(ana, bob);

        sendPoll(privateChat, ana, List.of("A", "B"), false, null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("POLL_GROUP_CHATS_ONLY"));
        sendPoll(chat, ana, List.of("A"), false, null).andExpect(status().isBadRequest());
        sendPoll(chat, ana, List.of("A", "B", "C", "D", "E", "F", "G"), false, null)
                .andExpect(status().isBadRequest());
        sendPoll(chat, ana, List.of("Sintra", " sintra"), false, null).andExpect(status().isUnprocessableEntity());
        sendPoll(chat, ana, List.of("A", "B"), false, Instant.now().plus(Duration.ofDays(15)))
                .andExpect(status().isUnprocessableEntity());
        sendPoll(chat, ana, List.of("A", "B"), false, Instant.now().minusSeconds(60))
                .andExpect(status().isUnprocessableEntity());
        sendMessage(chat, Caller.CUSTOMER, ana, Map.of("clientMessageId", "with-ai", "assistant", Map.of(),
                "poll", Map.of("question", "Q", "options", List.of("A", "B"))))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void each_member_has_one_vote_they_change_or_take_back_and_the_counts_follow() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID outsider = user();
        UUID chat = conversationOfGroup(group(ana, bob));
        String poll = poll(chat, ana, false);
        broker.reset();

        vote(poll, ana, "1").andExpect(status().isOk());
        vote(poll, bob, "2").andExpect(status().isOk());
        JsonNode changed = body(vote(poll, ana, "3").andExpect(status().isOk())).get("poll");

        assertThat(counts(changed)).containsExactly(0, 1, 1);
        assertThat(changed.get("voterCount").asInt()).isEqualTo(2);
        assertThat(changed.get("options").get(2).get("voterIds").get(0).asText()).isEqualTo(ana.toString());
        assertThat(broker.to(bob, ChatEventType.MESSAGE_UPDATED)).hasSize(3);
        MessageResponse live = (MessageResponse) broker.to(bob, ChatEventType.MESSAGE_UPDATED).get(2).payload();
        assertThat(live.poll().voterCount()).isEqualTo(2);

        vote(poll, ana, "1", "2").andExpect(status().isUnprocessableEntity());
        vote(poll, ana, "9").andExpect(status().isUnprocessableEntity());
        vote(poll, outsider, "1").andExpect(status().isForbidden());
        call(delete(MESSAGES + "/" + poll + "/poll-votes"), Caller.CUSTOMER, ana).andExpect(status().isOk());
        call(delete(MESSAGES + "/" + poll + "/poll-votes"), Caller.CUSTOMER, ana).andExpect(status().isOk());
        assertThat(counts(pollOf(poll, bob))).containsExactly(0, 1, 0);

        String several = poll(chat, ana, true);
        JsonNode both = body(vote(several, bob, "1", "3", "3").andExpect(status().isOk())).get("poll");
        assertThat(counts(both)).containsExactly(1, 0, 1);
        assertThat(both.get("voterCount").asInt()).isEqualTo(1);
        call(post(MESSAGES + "/" + new ObjectId() + "/poll-votes"), Caller.CUSTOMER, ana,
                Map.of("optionIds", List.of("1"))).andExpect(status().isForbidden());
    }

    @Test
    void votes_cast_at_the_same_moment_are_all_counted() throws Exception {
        UUID admin = user();
        List<UUID> voters = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            voters.add(user());
        }
        UUID chat = conversationOfGroup(group(admin, voters.toArray(UUID[]::new)));
        String poll = poll(chat, admin, false);

        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<?>> done = new ArrayList<>();
            for (int i = 0; i < voters.size(); i++) {
                UUID voter = voters.get(i);
                String option = String.valueOf(i % 3 + 1);
                done.add(pool.submit(() -> vote(poll, voter, option).andExpect(status().isOk())));
            }
            for (Future<?> each : done) {
                each.get();
            }
        } finally {
            pool.shutdown();
        }

        JsonNode counted = pollOf(poll, admin);
        assertThat(counted.get("voterCount").asInt()).isEqualTo(12);
        assertThat(counts(counted)).containsExactly(4, 4, 4);
    }

    @Test
    void its_author_or_a_group_admin_closes_it_and_a_poll_past_its_time_takes_no_votes() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID cid = user();
        UUID chat = conversationOfGroup(group(ana, bob, cid));
        String byHand = poll(chat, bob, false);
        vote(byHand, cid, "1");

        call(post(MESSAGES + "/" + byHand + "/poll/close"), Caller.CUSTOMER, cid).andExpect(status().isForbidden());
        JsonNode closed = body(call(post(MESSAGES + "/" + byHand + "/poll/close"), Caller.CUSTOMER, ana)
                .andExpect(status().isOk())).get("poll");
        assertThat(closed.get("isClosed").asBoolean()).isTrue();
        assertThat(counts(closed)).as("the votes stay").containsExactly(1, 0, 0);
        call(post(MESSAGES + "/" + byHand + "/poll/close"), Caller.CUSTOMER, bob).andExpect(status().isOk());
        vote(byHand, cid, "2").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("POLL_CLOSED"));
        call(delete(MESSAGES + "/" + byHand + "/poll-votes"), Caller.CUSTOMER, cid)
                .andExpect(status().isUnprocessableEntity());

        String timed = body(sendPoll(chat, bob, List.of("A", "B"), false, Instant.now().plus(Duration.ofHours(1)))
                .andExpect(status().isCreated())).get("id").asText();
        Instant past = Instant.now().minusSeconds(5).truncatedTo(ChronoUnit.MILLIS);
        mongo.updateFirst(new Query(Criteria.where("_id").is(new ObjectId(timed))),
                new Update().set("poll.closesAt", past), ChatMessage.class);
        vote(timed, cid, "1").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("POLL_CLOSED"));
        broker.reset();

        closeJob.run();
        closeJob.run();

        JsonNode afterJob = pollOf(timed, cid);
        assertThat(afterJob.get("isClosed").asBoolean()).isTrue();
        assertThat(Instant.parse(afterJob.get("closedAt").asText())).isEqualTo(past);
        assertThat(broker.to(cid, ChatEventType.MESSAGE_UPDATED)).as("once").hasSize(1);
        call(post(MESSAGES + "/" + say(chat, ana, "not a poll") + "/poll/close"), Caller.CUSTOMER, ana)
                .andExpect(status().isNotFound());
    }
}
