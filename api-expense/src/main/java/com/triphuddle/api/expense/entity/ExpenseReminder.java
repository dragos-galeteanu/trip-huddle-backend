package com.triphuddle.api.expense.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * A creditor's reminder to a debtor on a trip, kept to allow one a day per pair.
 */
@Entity
@Table(name = "expense_reminders")
@Getter
@Setter
@NoArgsConstructor
public class ExpenseReminder extends BaseJpaEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "from_user_id", nullable = false)
    private UUID fromUserId;

    @Column(name = "to_user_id", nullable = false)
    private UUID toUserId;
}
