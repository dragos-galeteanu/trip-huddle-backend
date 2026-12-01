package com.triphuddle.api.expense.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * One traveller's part of an expense.
 */
@Entity
@Table(name = "expense_shares", uniqueConstraints = @UniqueConstraint(name = "uk_expense_share_user",
        columnNames = {"expense_id", "user_id"}))
@Getter
@Setter
@NoArgsConstructor
public class ExpenseShare extends BaseJpaEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "expense_id", nullable = false)
    private Expense expense;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    // The shares or percentage entered, for SHARES and PERCENT splits.
    @Column(name = "weight")
    private Integer weight;
}
