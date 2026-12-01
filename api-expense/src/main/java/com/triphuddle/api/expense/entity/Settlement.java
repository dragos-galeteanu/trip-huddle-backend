package com.triphuddle.api.expense.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Money one traveller paid another to settle up, outside the app.
 */
@Entity
@Table(name = "expense_settlements", uniqueConstraints = @UniqueConstraint(
        name = "uk_expense_settlement_client_request", columnNames = "client_request_id"))
@Getter
@Setter
@NoArgsConstructor
public class Settlement extends BaseJpaEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "from_user_id", nullable = false)
    private UUID fromUserId;

    @Column(name = "to_user_id", nullable = false)
    private UUID toUserId;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "settled_on", nullable = false)
    private LocalDate settledOn;

    @Column(name = "recorded_by", nullable = false)
    private UUID recordedBy;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "client_request_id", nullable = false)
    private UUID clientRequestId;
}
