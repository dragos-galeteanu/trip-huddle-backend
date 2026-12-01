package com.triphuddle.api.expense.service;

import com.triphuddle.api.expense.config.ExpenseProperties;
import com.triphuddle.api.expense.entity.ExpenseTripPlan;
import com.triphuddle.api.expense.repository.ExpenseRepository;
import com.triphuddle.api.expense.repository.ExpenseTripPlanRepository;
import com.triphuddle.api.expense.repository.SettlementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * A disabled or deleted group's expenses stay readable for its members for the retention period, then go.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class RetentionService {

    private final ExpenseTripPlanRepository planRepository;
    private final ExpenseRepository expenseRepository;
    private final SettlementRepository settlementRepository;
    private final ExpenseProperties properties;
    private final Clock clock;

    /**
     * Remove the expenses and settlements of plans whose group closed before the retention period.
     *
     * @return how many plans' expenses were removed
     */
    public int removeExpired() {
        List<ExpenseTripPlan> expired = planRepository.findByGroupClosedAtBefore(
                clock.instant().minus(Duration.ofDays(properties.retentionDays())));
        if (expired.isEmpty()) {
            return 0;
        }
        List<UUID> planIds = expired.stream().map(ExpenseTripPlan::getPlanId).toList();
        expenseRepository.deleteAll(expenseRepository.findByPlanIdIn(planIds));
        settlementRepository.deleteByPlanIds(planIds);
        planRepository.deleteAll(expired);
        return expired.size();
    }
}
