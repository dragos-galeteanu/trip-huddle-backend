package com.triphuddle.api.expense.service;

import com.triphuddle.api.expense.entity.ExpenseTripPlan;
import com.triphuddle.api.expense.repository.ExpenseGroupMemberRepository;
import com.triphuddle.api.expense.repository.ExpenseRepository;
import com.triphuddle.api.expense.repository.ExpenseTripPlanRepository;
import com.triphuddle.api.expense.repository.SettlementRepository;
import com.triphuddle.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Who shares a trip, from the copies: its user, or its group's active members. Someone who left still reads what
 * involves them.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TripAccess {

    static final String ADMIN_ROLE = "ADMIN";

    private final ExpenseTripPlanRepository planRepository;
    private final ExpenseGroupMemberRepository memberRepository;
    private final ExpenseRepository expenseRepository;
    private final SettlementRepository settlementRepository;

    /**
     * Find a plan this service knows, deleted or not.
     *
     * @param planId the plan
     * @return the copy
     */
    public Optional<ExpenseTripPlan> find(UUID planId) {
        return planId == null ? Optional.empty() : planRepository.findByPlanId(planId)
                .filter(plan -> plan.getOwnerType() != null);
    }

    /**
     * Find a plan this service knows, or fail.
     *
     * @param planId the plan
     * @return the copy
     */
    public ExpenseTripPlan require(UUID planId) {
        return find(planId).orElseThrow(() -> new ResourceNotFoundException("Plan with id=%s not found"
                .formatted(planId)));
    }

    /**
     * The plan's travellers now.
     *
     * @param plan the plan
     * @return their IDs
     */
    public List<UUID> travellers(ExpenseTripPlan plan) {
        return "GROUP".equals(plan.getOwnerType()) ? memberRepository.findUserIdsByGroupId(plan.getGroupId())
                : List.of(plan.getOwnerId());
    }

    /**
     * Whether a user travels on the plan now.
     *
     * @param plan the plan
     * @param userId the user
     * @return true for its user or a member of its group
     */
    public boolean isTraveller(ExpenseTripPlan plan, UUID userId) {
        return "GROUP".equals(plan.getOwnerType()) ? memberRepository.existsByGroupIdAndUserId(plan.getGroupId(),
                userId) : plan.getOwnerId().equals(userId);
    }

    /**
     * Whether a user may read the plan's expenses: a traveller, or someone who left but paid, owes or settled.
     *
     * @param plan the plan
     * @param userId the user
     * @return true for them
     */
    public boolean canRead(ExpenseTripPlan plan, UUID userId) {
        return isTraveller(plan, userId) || expenseRepository.isInvolved(plan.getPlanId(), userId)
                || settlementRepository.isInvolved(plan.getPlanId(), userId);
    }

    /**
     * Whether the plan's expenses can still change: the plan is not deleted and its group not closed.
     *
     * @param plan the plan
     * @return true if they can
     */
    public boolean isOpen(ExpenseTripPlan plan) {
        return plan.getDeletedAt() == null && plan.getGroupClosedAt() == null;
    }

    /**
     * Whether a user is an admin of the plan's group.
     *
     * @param plan the plan
     * @param userId the user
     * @return true for an admin of a group's plan
     */
    public boolean isGroupAdmin(ExpenseTripPlan plan, UUID userId) {
        return "GROUP".equals(plan.getOwnerType())
                && memberRepository.existsByGroupIdAndUserIdAndRole(plan.getGroupId(), userId, ADMIN_ROLE);
    }
}
