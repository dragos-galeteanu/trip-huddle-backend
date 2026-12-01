package com.triphuddle.api.chat.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.group.GroupCreatedEvent;
import com.triphuddle.amqp.group.GroupDisabledEvent;
import com.triphuddle.amqp.group.GroupMembershipCreatedEvent;
import com.triphuddle.amqp.group.GroupMembershipDeletedEvent;
import com.triphuddle.amqp.user.UserDisabledEvent;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CHT-17: the people a user may start a private chat with are those who share an active group chat with them; a
 * new private chat needs one, unless staff open it, and one already started still opens.
 */
class ContactsIT extends ChatApiSupport {

    static final String CONTACTS = "/api/v1/chats/contacts";

    /** A membership the test can end; returns its ID. */
    UUID join(UUID groupId, UUID userId) {
        UUID membershipId = UUID.randomUUID();
        groupEvents.onMembershipCreated(new GroupMembershipCreatedEvent(membershipId, groupId, userId, "MEMBER"));
        return membershipId;
    }

    UUID newGroup(UUID admin) {
        UUID groupId = UUID.randomUUID();
        groupEvents.onGroupCreated(new GroupCreatedEvent(groupId, "Trip"));
        groupEvents.onMembershipCreated(new GroupMembershipCreatedEvent(UUID.randomUUID(), groupId, admin, "ADMIN"));
        return groupId;
    }

    Map<String, List<String>> contactsOf(JsonNode page) {
        Map<String, List<String>> contacts = new LinkedHashMap<>();
        page.get("data").forEach(contact -> {
            List<String> groups = new ArrayList<>();
            contact.get("groupIds").forEach(group -> groups.add(group.asText()));
            contacts.put(contact.get("userId").asText(), groups);
        });
        return contacts;
    }

    ResultActions open(Caller caller, UUID callerId, UUID other) throws Exception {
        return call(post(CONVERSATIONS + "/private"), caller, callerId, Map.of("userId", other));
    }

    @Test
    void my_contacts_are_the_active_members_of_my_groups_chats_with_the_groups_we_share() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID cid = user();
        UUID dan = user();
        UUID eve = user();
        UUID fay = user();
        UUID gus = user();
        UUID hal = user();
        UUID lisbon = newGroup(ana);
        UUID porto = newGroup(bob);
        UUID closed = newGroup(ana);
        join(lisbon, bob);
        join(lisbon, cid);
        join(lisbon, eve);
        join(lisbon, fay);
        UUID gusInLisbon = join(lisbon, gus);
        join(porto, ana);
        join(porto, dan);
        join(closed, hal);
        call(post(BLOCKS), Caller.CUSTOMER, eve, Map.of("userId", ana)).andExpect(status().isCreated());
        userEvents.onUserDisabled(new UserDisabledEvent(fay));
        groupEvents.onMembershipDeleted(new GroupMembershipDeletedEvent(gusInLisbon, lisbon, gus, "MEMBER"));
        groupEvents.onGroupDisabled(new GroupDisabledEvent(closed, "Trip"));

        Map<String, List<String>> contacts = contactsOf(body(call(get(CONTACTS + "?limit=50"), Caller.CUSTOMER, ana)
                .andExpect(status().isOk())));

        assertThat(contacts).as("not the blocked, the disabled, who left, nor a closed group's")
                .containsOnlyKeys(bob.toString(), cid.toString(), dan.toString());
        List<String> both = new ArrayList<>(List.of(lisbon.toString(), porto.toString()));
        both.sort((a, b) -> UUID.fromString(a).compareTo(UUID.fromString(b)));
        assertThat(contacts.get(bob.toString())).containsExactlyElementsOf(both);
        assertThat(contacts.get(dan.toString())).containsExactly(porto.toString());
        assertThat(contactsOf(body(call(get(CONTACTS), Caller.CUSTOMER, eve)))).as("blocks go both ways")
                .doesNotContainKey(ana.toString());
        assertThat(contactsOf(body(call(get(CONTACTS), Caller.CUSTOMER, user())))).isEmpty();
        call(get(CONTACTS), Caller.ANONYMOUS, ana).andExpect(status().isUnauthorized());
    }

    @Test
    void contacts_page_by_user_id_without_repeats() throws Exception {
        UUID ana = user();
        UUID lisbon = newGroup(ana);
        List<String> members = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            UUID member = user();
            join(lisbon, member);
            members.add(member.toString());
        }

        JsonNode first = body(call(get(CONTACTS + "?limit=2"), Caller.CUSTOMER, ana));
        List<String> seen = new ArrayList<>(contactsOf(first).keySet());
        JsonNode next = first;
        while (next.get("hasMore").asBoolean()) {
            next = body(call(get(CONTACTS + "?limit=2&cursor=" + next.get("nextCursor").asText()), Caller.CUSTOMER,
                    ana));
            seen.addAll(contactsOf(next).keySet());
        }

        assertThat(first.get("data")).hasSize(2);
        assertThat(seen).containsExactlyInAnyOrderElementsOf(members).doesNotHaveDuplicates();
        assertThat(seen).isSortedAccordingTo((a, b) -> UUID.fromString(a).compareTo(UUID.fromString(b)));
    }

    @Test
    void a_new_private_chat_needs_a_shared_group_but_one_already_started_still_opens() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID stranger = user();
        UUID lisbon = newGroup(ana);
        UUID bobInLisbon = join(lisbon, bob);

        open(Caller.CUSTOMER, ana, stranger).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("NO_SHARED_GROUP"));
        UUID chat = idOf(body(open(Caller.CUSTOMER, ana, bob).andExpect(status().isOk())));

        groupEvents.onMembershipDeleted(new GroupMembershipDeletedEvent(bobInLisbon, lisbon, bob, "MEMBER"));
        assertThat(idOf(body(open(Caller.CUSTOMER, bob, ana).andExpect(status().isOk()))))
                .as("the chat they already have").isEqualTo(chat);
        open(Caller.SUPPORT, UUID.randomUUID(), stranger).andExpect(status().isOk());
        open(Caller.ADMIN, UUID.randomUUID(), stranger).andExpect(status().isOk());
    }
}
