package com.triphuddle.api.expense.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A trip plan as api-destination last announced it.
 */
@Entity
@Table(name = "expense_trip_plans", uniqueConstraints = @UniqueConstraint(name = "uk_expense_trip_plan",
        columnNames = "plan_id"))
@Getter
@Setter
@NoArgsConstructor
public class ExpenseTripPlan extends BaseJpaEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    // USER or GROUP; null, as is the owner, for a plan heard of only by its deletion.
    @Column(name = "owner_type", length = 16)
    private String ownerType;

    @Column(name = "owner_id")
    private UUID ownerId;

    @Column(name = "group_id")
    private UUID groupId;

    @Column(name = "title")
    private String title;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "group_closed_at")
    private Instant groupClosedAt;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;
}
