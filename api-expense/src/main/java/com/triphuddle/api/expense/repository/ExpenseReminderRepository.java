package com.triphuddle.api.expense.repository;

import com.triphuddle.api.expense.entity.ExpenseReminder;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.UUID;

/**
 * Data access for {@link ExpenseReminder}.
 */
@Repository
public interface ExpenseReminderRepository extends BaseJpaRepository<ExpenseReminder, UUID> {

    /**
     * Check if a creditor reminded a debtor about a plan since a moment.
     *
     * @param planId the plan
     * @param fromUserId the creditor
     * @param toUserId the debtor
     * @param since the start of the window
     * @return true if they did
     */
    boolean existsByPlanIdAndFromUserIdAndToUserIdAndCreatedAtAfter(UUID planId, UUID fromUserId, UUID toUserId,
                                                                    Instant since);
}
