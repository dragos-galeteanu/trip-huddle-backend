package com.triphuddle.api.expense.service;

import com.triphuddle.amqp.expense.ExpenseChangeType;
import com.triphuddle.api.expense.dto.BalancesResponse;
import com.triphuddle.api.expense.dto.ReminderRequest;
import com.triphuddle.api.expense.dto.SettlementRequest;
import com.triphuddle.api.expense.dto.SettlementResponse;
import com.triphuddle.api.expense.dto.SummaryResponse;
import com.triphuddle.api.expense.entity.ExpenseReminder;
import com.triphuddle.api.expense.entity.ExpenseTripPlan;
import com.triphuddle.api.expense.entity.Settlement;
import com.triphuddle.api.expense.repository.ExpenseReminderRepository;
import com.triphuddle.api.expense.repository.ExpenseRepository;
import com.triphuddle.api.expense.repository.ExpenseTripPlanRepository;
import com.triphuddle.api.expense.repository.SettlementRepository;
import com.triphuddle.common.exception.BusinessRuleException;
import com.triphuddle.common.exception.ResourceNotFoundException;
import com.triphuddle.common.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Balances, settling up and reminders. A settlement can't exceed what the payer owes and the payee is owed in that
 * currency, and settlements of a trip are recorded one at a time so two can't both pass that check.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class SettlementService {

    static final Duration REMINDER_EVERY = Duration.ofHours(24);

    private final SettlementRepository settlementRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseTripPlanRepository planRepository;
    private final ExpenseReminderRepository reminderRepository;
    private final TripAccess tripAccess;
    private final ExpenseNotifier notifier;
    private final Clock clock;

    /**
     * Work out who owes whom on a trip.
     *
     * @param planId the plan
     * @return the balances, per currency
     */
    @Transactional(readOnly = true)
    public BalancesResponse balances(UUID planId) {
        tripAccess.require(planId);
        return BalanceCalculator.balances(expenseRepository.findLiveWithShares(planId),
                settlementRepository.findByPlanIdAndDeletedAtIsNullOrderByCreatedAtDesc(planId));
    }

    /**
     * Record a settlement; the same {@code clientRequestId} again returns the first one.
     *
     * @param planId the plan
     * @param request the settlement
     * @param userId who records it: one of the two, or an admin of the plan's group
     * @return the settlement
     */
    public SettlementResponse record(UUID planId, SettlementRequest request, UUID userId) {
        Optional<Settlement> existing = settlementRepository.findByClientRequestId(request.getClientRequestId());
        if (existing.isPresent()) {
            if (!existing.get().getPlanId().equals(planId)) {
                throw new IllegalStateException("The clientRequestId was used for another trip");
            }
            return toResponse(existing.get());
        }
        // Locked first, so two settlements of the trip are checked against the balances one after the other.
        ExpenseTripPlan plan = planRepository.lockByPlanId(planId).filter(found -> found.getOwnerType() != null)
                .orElseThrow(() -> new ResourceNotFoundException("Plan with id=%s not found".formatted(planId)));
        if (!tripAccess.isOpen(plan)) {
            throw new BusinessRuleException(ExpenseErrorCodes.PLAN_READ_ONLY,
                    "The trip's expenses can no longer change");
        }
        if (!userId.equals(request.getFromUserId()) && !userId.equals(request.getToUserId())
                && !tripAccess.isGroupAdmin(plan, userId)) {
            throw new AccessDeniedException("Only the two travellers or a group admin record a settlement");
        }
        if (request.getFromUserId().equals(request.getToUserId())) {
            throw new IllegalStateException("A settlement is between two travellers");
        }
        String currency = request.getCurrency().toUpperCase(Locale.ROOT);
        BalancesResponse balances = balances(planId);
        long owes = -BalanceCalculator.netOf(balances, currency, request.getFromUserId());
        long owed = BalanceCalculator.netOf(balances, currency, request.getToUserId());
        long most = Math.min(owes, owed);
        if (request.getAmountMinor() > most) {
            throw new BusinessRuleException(ExpenseErrorCodes.SETTLEMENT_TOO_LARGE,
                    "At most %s can be settled between them".formatted(
                    Money.format(Math.max(most, 0), currency)));
        }
        Settlement settlement = new Settlement();
        settlement.setPlanId(planId);
        settlement.setFromUserId(request.getFromUserId());
        settlement.setToUserId(request.getToUserId());
        settlement.setAmountMinor(request.getAmountMinor());
        settlement.setCurrency(currency);
        settlement.setSettledOn(request.getSettledOn());
        settlement.setRecordedBy(userId);
        settlement.setNote(request.getNote() == null || request.getNote().isBlank() ? null : request.getNote().strip());
        settlement.setClientRequestId(request.getClientRequestId());
        Settlement saved = settlementRepository.saveAndFlush(settlement);
        notifier.changed(plan, ExpenseChangeType.SETTLEMENT_RECORDED, userId, saved.getId(), null,
                saved.getAmountMinor(), currency);
        log.info("Settlement recorded [id={}, planId={}]", saved.getId(), planId);
        return toResponse(saved);
    }

    /**
     * Delete a settlement.
     *
     * @param settlementId the settlement
     * @param userId who deletes it
     */
    public void delete(UUID settlementId, UUID userId) {
        Settlement settlement = find(settlementId);
        ExpenseTripPlan plan = tripAccess.require(settlement.getPlanId());
        if (!tripAccess.isOpen(plan)) {
            throw new BusinessRuleException(ExpenseErrorCodes.PLAN_READ_ONLY,
                    "The trip's expenses can no longer change");
        }
        settlement.setDeletedAt(clock.instant());
        settlementRepository.saveAndFlush(settlement);
        notifier.changed(plan, ExpenseChangeType.SETTLEMENT_DELETED, userId, settlement.getId(), null,
                settlement.getAmountMinor(), settlement.getCurrency());
    }

    /**
     * Get a plan's settlements, the newest first.
     *
     * @param planId the plan
     * @return the settlements
     */
    @Transactional(readOnly = true)
    public List<SettlementResponse> getForPlan(UUID planId) {
        tripAccess.require(planId);
        return settlementRepository.findByPlanIdAndDeletedAtIsNullOrderByCreatedAtDesc(planId).stream()
                .map(SettlementService::toResponse).toList();
    }

    /**
     * Remind a traveller that they owe the caller money, at most once a day per pair and trip.
     *
     * @param planId the plan
     * @param request who, and in which currency
     * @param userId the caller, who must be owed
     */
    public void remind(UUID planId, ReminderRequest request, UUID userId) {
        ExpenseTripPlan plan = tripAccess.require(planId);
        if (request.getUserId().equals(userId)) {
            throw new IllegalStateException("You can't remind yourself");
        }
        BalancesResponse balances = balances(planId);
        List<String> currencies = request.getCurrency() == null
                ? balances.perCurrency().stream().map(BalancesResponse.CurrencyBalances::currency).toList()
                : List.of(request.getCurrency().toUpperCase(Locale.ROOT));
        String currency = null;
        long amount = 0;
        for (String candidate : currencies) {
            long owed = Math.min(BalanceCalculator.netOf(balances, candidate, userId),
                    -BalanceCalculator.netOf(balances, candidate, request.getUserId()));
            if (owed > 0) {
                currency = candidate;
                amount = owed;
                break;
            }
        }
        if (currency == null) {
            throw new BusinessRuleException(ExpenseErrorCodes.NOTHING_OWED, "They don't owe you anything on this trip");
        }
        if (reminderRepository.existsByPlanIdAndFromUserIdAndToUserIdAndCreatedAtAfter(planId, userId,
                request.getUserId(), clock.instant().minus(REMINDER_EVERY))) {
            throw new TooManyRequestsException(ExpenseErrorCodes.REMINDER_TOO_SOON,
                    "You already reminded them about this trip in the last 24 hours");
        }
        ExpenseReminder reminder = new ExpenseReminder();
        reminder.setPlanId(planId);
        reminder.setFromUserId(userId);
        reminder.setToUserId(request.getUserId());
        reminderRepository.save(reminder);
        notifier.reminder(plan, userId, request.getUserId(), amount, currency);
        log.info("Expense reminder sent [planId={}, from={}, to={}]", planId, userId, request.getUserId());
    }

    /**
     * Where the user stands on each trip they paid, owe or settled on, per currency.
     *
     * @param userId the user
     * @return a line per trip and currency with a balance, the user owed or owing
     */
    @Transactional(readOnly = true)
    public List<SummaryResponse> summary(UUID userId) {
        Set<UUID> planIds = new LinkedHashSet<>(expenseRepository.findPlanIdsInvolving(userId));
        planIds.addAll(settlementRepository.findPlanIdsInvolving(userId));
        Map<UUID, ExpenseTripPlan> plans = planRepository.findByPlanIdIn(planIds).stream()
                .collect(Collectors.toMap(ExpenseTripPlan::getPlanId, Function.identity()));
        List<SummaryResponse> lines = new ArrayList<>();
        for (UUID planId : planIds) {
            BalancesResponse balances = BalanceCalculator.balances(expenseRepository.findLiveWithShares(planId),
                    settlementRepository.findByPlanIdAndDeletedAtIsNullOrderByCreatedAtDesc(planId));
            for (BalancesResponse.CurrencyBalances entry : balances.perCurrency()) {
                long net = BalanceCalculator.netOf(balances, entry.currency(), userId);
                if (net != 0) {
                    ExpenseTripPlan plan = plans.get(planId);
                    lines.add(new SummaryResponse(planId, plan == null ? null : plan.getTitle(), entry.currency(),
                            net));
                }
            }
        }
        return lines;
    }

    /**
     * Find a live settlement.
     *
     * @param settlementId the settlement
     * @return the settlement, or empty
     */
    @Transactional(readOnly = true)
    public Optional<Settlement> findLive(UUID settlementId) {
        return settlementId == null ? Optional.empty()
                : settlementRepository.findByIdAndDeletedAtIsNull(settlementId);
    }

    private Settlement find(UUID settlementId) {
        return settlementRepository.findByIdAndDeletedAtIsNull(settlementId).orElseThrow(() ->
                new ResourceNotFoundException("Settlement with id=%s not found".formatted(settlementId)));
    }

    private static SettlementResponse toResponse(Settlement settlement) {
        return new SettlementResponse(settlement.getId(), settlement.getPlanId(), settlement.getFromUserId(),
                settlement.getToUserId(), settlement.getAmountMinor(), settlement.getCurrency(),
                settlement.getSettledOn(), settlement.getRecordedBy(), settlement.getNote(), settlement.getCreatedAt());
    }
}
