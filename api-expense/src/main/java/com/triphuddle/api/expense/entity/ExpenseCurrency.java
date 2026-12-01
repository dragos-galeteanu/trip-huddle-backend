package com.triphuddle.api.expense.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * A currency as api-platform last announced it; expenses are recorded only in active ones.
 */
@Entity
@Table(name = "expense_currencies", uniqueConstraints = @UniqueConstraint(name = "uk_expense_currency",
        columnNames = "currency_id"))
@Getter
@Setter
@NoArgsConstructor
public class ExpenseCurrency extends BaseJpaEntity {

    @Column(name = "currency_id", nullable = false)
    private UUID currencyId;

    // ISO 4217, upper case.
    @Column(name = "code", nullable = false, length = 3)
    private String code;
}
