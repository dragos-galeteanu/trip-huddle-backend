package com.triphuddle.api.expense.repository;

import com.triphuddle.api.expense.entity.ExpenseCurrency;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link ExpenseCurrency}.
 */
@Repository
public interface ExpenseCurrencyRepository extends BaseJpaRepository<ExpenseCurrency, UUID> {

    /**
     * Find the copy of a currency.
     *
     * @param currencyId api-platform's ID of the currency
     * @return the copy
     */
    Optional<ExpenseCurrency> findByCurrencyId(UUID currencyId);

    /**
     * Check if a currency is active.
     *
     * @param code its ISO 4217 code
     * @return true if it is neither disabled nor deleted
     */
    boolean existsByCodeAndDisabledAtIsNullAndDeletedAtIsNull(String code);
}
