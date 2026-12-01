package com.triphuddle.api.expense.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Money one traveller paid for others on a trip, and how it is split between them.
 */
@Entity
@Table(name = "expenses", uniqueConstraints = @UniqueConstraint(name = "uk_expense_client_request",
        columnNames = "client_request_id"))
@Getter
@Setter
@NoArgsConstructor
public class Expense extends BaseJpaEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "paid_by", nullable = false)
    private UUID paidBy;

    @Column(name = "title", nullable = false, length = 140)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 24)
    private ExpenseCategory category;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "spent_on", nullable = false)
    private LocalDate spentOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_type", nullable = false, length = 16)
    private SplitType splitType;

    @Column(name = "note", length = 1000)
    private String note;

    // The client's ID for the create, so a double tap records it once.
    @Column(name = "client_request_id", nullable = false)
    private UUID clientRequestId;

    @OneToMany(mappedBy = "expense", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("userId asc")
    private List<ExpenseShare> shares = new ArrayList<>();
}
