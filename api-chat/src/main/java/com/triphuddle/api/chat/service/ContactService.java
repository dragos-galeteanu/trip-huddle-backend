package com.triphuddle.api.chat.service;

import com.triphuddle.api.chat.dto.ContactResponse;
import com.triphuddle.api.chat.repository.ConversationParticipantRepository;
import com.triphuddle.api.chat.repository.GroupContactRow;
import com.triphuddle.api.chat.repository.UserBlockRepository;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.dto.PageCursor;
import com.triphuddle.common.filter.CursorPaginationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The people a user may start a private chat with: those who share a group chat with them. There is no directory
 * of all users to search.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ContactService {

    private final ConversationParticipantRepository participantRepository;
    private final UserBlockRepository userBlockRepository;
    private final ChatUserService chatUserService;

    /**
     * Get a page of a user's contacts, by user ID: fellow active members of their groups' chats, without anyone
     * blocked either way and without disabled or deleted users.
     *
     * @param userId the user
     * @param filter the cursor and page size
     * @return a page of contacts with the groups they share
     */
    public CursorPaginated<ContactResponse> contactsOf(UUID userId, CursorPaginationFilter filter) {
        // Groups are small, so a user's contacts are gathered whole, then paged.
        Map<UUID, Set<UUID>> groupsByUser = new TreeMap<>();
        for (GroupContactRow row : participantRepository.findGroupContacts(userId)) {
            groupsByUser.computeIfAbsent(row.userId(), key -> new TreeSet<>()).add(row.groupId());
        }
        if (!groupsByUser.isEmpty()) {
            groupsByUser.keySet().removeAll(userBlockRepository.findBlockedEitherWay(userId, groupsByUser.keySet()));
        }
        if (!groupsByUser.isEmpty()) {
            groupsByUser.keySet().removeAll(chatUserService.findInactive(groupsByUser.keySet()));
        }
        PageCursor cursor = PageCursor.decode(filter.getCursor(), 1);
        UUID after = cursor == null ? null : cursor.uuidAt(0);
        List<ContactResponse> page = new ArrayList<>();
        for (Map.Entry<UUID, Set<UUID>> contact : groupsByUser.entrySet()) {
            if (after != null && contact.getKey().compareTo(after) <= 0) {
                continue;
            }
            page.add(new ContactResponse(contact.getKey(), List.copyOf(contact.getValue())));
            if (page.size() > filter.getLimit()) {
                break;
            }
        }
        return CursorPaginated.of(page, filter.getLimit(), contact -> PageCursor.of(contact.userId()),
                contacts -> contacts);
    }
}
