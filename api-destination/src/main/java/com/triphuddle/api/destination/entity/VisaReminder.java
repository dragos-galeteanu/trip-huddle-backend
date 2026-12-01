package com.triphuddle.api.destination.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * A group admin's reminder to a fellow traveller to enter their travel documents, kept to allow one a day.
 */
@Entity
@Table(name = "destination_visa_reminders")
@Getter
@Setter
@NoArgsConstructor
public class VisaReminder extends BaseJpaEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "requested_by_user_id", nullable = false)
    private UUID requestedByUserId;
}
