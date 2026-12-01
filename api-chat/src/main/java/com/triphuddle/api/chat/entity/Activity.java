package com.triphuddle.api.chat.entity;

import com.triphuddle.common.entity.BaseMongoDocument;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An entry of the activity feed: something that happened in a group or a trip, for the users who could see it then.
 * It keeps no text, only what clients need to write it.
 */
@Document(collection = "activities")
@CompoundIndexes({
        // A user's feed, newest first; the ID breaks ties for the cursor.
        @CompoundIndex(name = "ix_activity_audience_time", def = "{'audienceUserIds': 1, 'occurredAt': -1, '_id': -1}")
})
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class Activity extends BaseMongoDocument {

    private List<UUID> audienceUserIds = new ArrayList<>();

    private UUID groupId;

    private UUID planId;

    private UUID actorUserId;

    private ActivityType type;

    // What it happened to, such as an item, a comment or a membership; null when the type says enough.
    private UUID targetId;

    private Map<String, String> params = new HashMap<>();

    // Entries are kept 90 days.
    @Indexed(name = "ttl_activity_occurred_at", expireAfter = "90d")
    private Instant occurredAt;

    // The event it came from, so a redelivered event adds nothing.
    @Indexed(name = "uk_activity_source_event", unique = true)
    private String sourceEventId;

    // Votes by one person on one trip within the same 10 minutes share an entry.
    @Indexed(name = "uk_activity_collapse_key", unique = true, sparse = true)
    private String collapseKey;

    // How many events the entry stands for: more than 1 only for collapsed votes.
    private int count = 1;
}
