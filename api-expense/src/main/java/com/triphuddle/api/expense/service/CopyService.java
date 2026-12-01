package com.triphuddle.api.expense.service;

import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.destination.TripPlanDeletedEvent;
import com.triphuddle.api.expense.entity.ExpenseCurrency;
import com.triphuddle.api.expense.entity.ExpenseGroupMember;
import com.triphuddle.api.expense.entity.ExpenseTripPlan;
import com.triphuddle.api.expense.repository.ExpenseCurrencyRepository;
import com.triphuddle.api.expense.repository.ExpenseGroupMemberRepository;
import com.triphuddle.api.expense.repository.ExpenseRepository;
import com.triphuddle.api.expense.repository.ExpenseTripPlanRepository;
import com.triphuddle.api.expense.repository.SettlementRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Keeps the copies of other services' data this service needs: trip plans, group members and currencies. Each copy
 * copes with repeated and out-of-order events.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class CopyService {

    private final ExpenseTripPlanRepository planRepository;
    private final ExpenseGroupMemberRepository memberRepository;
    private final ExpenseCurrencyRepository currencyRepository;
    private final ExpenseRepository expenseRepository;
    private final SettlementRepository settlementRepository;
    private final Clock clock;

    /**
     * Record a plan that was created or changed; the latest change wins, and a deleted plan stays deleted.
     *
     * @param event the plan
     */
    public void onPlanChanged(TripPlanChangedEvent event) {
        ExpenseTripPlan plan = planRepository.findByPlanId(event.planId()).orElseGet(ExpenseTripPlan::new);
        if (plan.getDeletedAt() != null
                || plan.getChangedAt() != null && !event.changedAt().isAfter(plan.getChangedAt())) {
            return;
        }
        plan.setPlanId(event.planId());
        plan.setOwnerType(event.ownerType());
        plan.setOwnerId(event.ownerId());
        plan.setGroupId(event.groupId());
        plan.setTitle(event.title());
        plan.setStartDate(event.startDate());
        plan.setEndDate(event.endDate());
        plan.setChangedAt(event.changedAt());
        planRepository.save(plan);
        log.info("Trip plan recorded [planId={}]", event.planId());
    }

    /**
     * Mark a plan deleted, even one never heard of, so a late change can't bring it back. Its expenses stay
     * readable, and can't change.
     *
     * @param event the plan
     */
    public void onPlanDeleted(TripPlanDeletedEvent event) {
        ExpenseTripPlan plan = planRepository.findByPlanId(event.planId()).orElseGet(() -> {
            ExpenseTripPlan unknown = new ExpenseTripPlan();
            unknown.setPlanId(event.planId());
            unknown.setGroupId(event.groupId());
            unknown.setChangedAt(event.changedAt());
            return unknown;
        });
        if (plan.getDeletedAt() == null) {
            plan.setDeletedAt(event.changedAt());
            planRepository.save(plan);
            log.info("Trip plan deleted [planId={}]", event.planId());
        }
    }

    /**
     * Record a membership that was created or changed.
     *
     * @param membershipId the membership
     * @param groupId its group
     * @param userId its user
     * @param role ADMIN or MEMBER
     */
    public void onMembershipChanged(UUID membershipId, UUID groupId, UUID userId, String role) {
        ExpenseGroupMember member = memberRepository.findByMembershipId(membershipId)
                .orElseGet(ExpenseGroupMember::new);
        member.setMembershipId(membershipId);
        member.setGroupId(groupId);
        member.setUserId(userId);
        member.setRole(role);
        memberRepository.save(member);
    }

    /**
     * Forget a membership that ended: the user keeps their past shares, but can't be added to new expenses.
     *
     * @param membershipId the membership
     */
    public void onMembershipRemoved(UUID membershipId) {
        memberRepository.deleteByMembershipId(membershipId);
    }

    /**
     * Close a disabled or deleted group's plans: their expenses become read-only, and are removed later.
     *
     * @param groupId the group
     */
    public void onGroupClosed(UUID groupId) {
        int plans = planRepository.closeGroup(groupId, clock.instant());
        log.info("Group closed [groupId={}, plans={}]", groupId, plans);
    }

    /**
     * Record a currency that was created, as active.
     *
     * @param currencyId api-platform's ID
     * @param code its ISO 4217 code
     */
    public void onCurrencyCreated(UUID currencyId, String code) {
        ExpenseCurrency currency = currencyRepository.findByCurrencyId(currencyId).orElseGet(ExpenseCurrency::new);
        if (currency.getDeletedAt() != null) {
            return;
        }
        currency.setCurrencyId(currencyId);
        currency.setCode(code.toUpperCase(Locale.ROOT));
        currencyRepository.save(currency);
    }

    /**
     * Stop new expenses in a currency that was disabled or deleted; those recorded in it stay.
     *
     * @param currencyId api-platform's ID
     * @param code its ISO 4217 code
     * @param isDeleted whether it was deleted rather than disabled
     */
    public void onCurrencyRemoved(UUID currencyId, String code, boolean isDeleted) {
        ExpenseCurrency currency = currencyRepository.findByCurrencyId(currencyId).orElseGet(() -> {
            ExpenseCurrency unknown = new ExpenseCurrency();
            unknown.setCurrencyId(currencyId);
            unknown.setCode(code.toUpperCase(Locale.ROOT));
            return unknown;
        });
        Instant now = clock.instant();
        if (isDeleted) {
            currency.setDeletedAt(now);
        } else {
            currency.setDisabledAt(now);
        }
        currencyRepository.save(currency);
    }

    /**
     * Forget what a deleted user wrote: the notes of their expenses and settlements. The amounts stay, as others'
     * balances depend on them.
     *
     * @param userId the user
     */
    public void onUserDeleted(UUID userId) {
        int expenses = expenseRepository.forgetNotes(userId);
        int settlements = settlementRepository.forgetNotes(userId);
        log.info("Deleted user's notes emptied [userId={}, expenses={}, settlements={}]", userId, expenses,
                settlements);
    }
}
