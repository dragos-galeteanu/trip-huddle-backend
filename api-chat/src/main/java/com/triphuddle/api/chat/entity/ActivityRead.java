package com.triphuddle.api.chat.entity;

import com.triphuddle.common.entity.BaseMongoDocument;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.UUID;

/**
 * How far a user has seen their activity feed, so the bell can count what is new. It only moves forward.
 */
@Document(collection = "activity_reads")
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class ActivityRead extends BaseMongoDocument {

    @Indexed(name = "uk_activity_read_user", unique = true)
    private UUID userId;

    private Instant seenUpTo;
}
