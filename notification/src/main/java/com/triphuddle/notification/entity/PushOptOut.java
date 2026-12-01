package com.triphuddle.notification.entity;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * A copy of the pushes a user turned off, from api-user's settings, so they are left out of those pushes.
 */
@Document(collection = "push_opt_outs")
@Data
@NoArgsConstructor
public class PushOptOut {

    @Id
    private ObjectId id;

    @Indexed(unique = true)
    private UUID userId;

    // NotificationType names; a push whose data.type is one of them skips this user.
    private Set<String> disabledTypes = new HashSet<>();

    // When api-user changed them; an older copy arriving late is ignored.
    private Instant changedAt;
}
