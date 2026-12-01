package com.triphuddle.api.expense.service;

import com.triphuddle.amqp.expense.ExpenseChangeType;
import com.triphuddle.api.expense.dto.ExpenseRequest;
import com.triphuddle.api.expense.dto.ExpenseResponse;
import com.triphuddle.api.expense.entity.Expense;
import com.triphuddle.api.expense.entity.ExpenseShare;
import com.triphuddle.api.expense.entity.ExpenseTripPlan;
import com.triphuddle.api.expense.repository.ExpenseCurrencyRepository;
import com.triphuddle.api.expense.repository.ExpenseRepository;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.dto.PageCursor;
import com.triphuddle.common.exception.BusinessRuleException;
import com.triphuddle.common.exception.ResourceNotFoundException;
import com.triphuddle.common.filter.CursorPaginationFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A trip's shared expenses: who paid, how much, in which currency, and how it is split. Only travellers of an open
 * plan record them; a creator, payer or group admin changes or deletes them.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseCurrencyRepository currencyRepository;
    private final TripAccess tripAccess;
    private final ExpenseNotifier notifier;

    /**
     * Record an expense; the same {@code clientRequestId} again returns the first one.
     *
     * @param planId the plan
     * @param request the expense
     * @param userId who records it
     * @return the expense
     */
    public ExpenseResponse create(UUID planId, ExpenseRequest request, UUID userId) {
        if (request.getClientRequestId() == null) {
            throw new IllegalStateException("A clientRequestId is needed to record an expense");
        }
        Optional<Expense> existing = expenseRepository.findByClientRequestId(request.getClientRequestId());
        if (existing.isPresent()) {
            if (!existing.get().getPlanId().equals(planId)) {
                throw new IllegalStateException("The clientRequestId was used for another trip");
            }
            return toResponse(existing.get());
        }
        ExpenseTripPlan plan = requireOpen(planId);
        Expense expense = new Expense();
        expense.setPlanId(planId);
        expense.setCreatedBy(userId);
        expense.setClientRequestId(request.getClientRequestId());
        apply(expense, request, plan, Set.of());
        Expense saved = expenseRepository.saveAndFlush(expense);
        notifier.changed(plan, ExpenseChangeType.EXPENSE_CREATED, userId, saved.getId(), saved.getTitle(),
                saved.getAmountMinor(), saved.getCurrency());
        log.info("Expense recorded [id={}, planId={}, amount={} {}]", saved.getId(), planId, saved.getAmountMinor(),
                saved.getCurrency());
        return toResponse(saved);
    }

    /**
     * Change an expense; whoever already has a part of it keeps being allowed in it, even after leaving the group.
     *
     * @param expenseId the expense
     * @param request the new expense
     * @param userId who changes it
     * @return the expense
     */
    public ExpenseResponse update(UUID expenseId, ExpenseRequest request, UUID userId) {
        Expense expense = find(expenseId);
        ExpenseTripPlan plan = requireOpen(expense.getPlanId());
        Set<UUID> already = new HashSet<>();
        already.add(expense.getPaidBy());
        expense.getShares().forEach(share -> already.add(share.getUserId()));
        expense.getShares().clear();
        expenseRepository.flush();
        apply(expense, request, plan, already);
        Expense saved = expenseRepository.saveAndFlush(expense);
        notifier.changed(plan, ExpenseChangeType.EXPENSE_UPDATED, userId, saved.getId(), saved.getTitle(),
                saved.getAmountMinor(), saved.getCurrency());
        return toResponse(saved);
    }

    /**
     * Delete an expense.
     *
     * @param expenseId the expense
     * @param userId who deletes it
     */
    public void delete(UUID expenseId, UUID userId) {
        Expense expense = find(expenseId);
        ExpenseTripPlan plan = requireOpen(expense.getPlanId());
        expense.setDeletedAt(Instant.now());
        expenseRepository.saveAndFlush(expense);
        notifier.changed(plan, ExpenseChangeType.EXPENSE_DELETED, userId, expense.getId(), expense.getTitle(),
                expense.getAmountMinor(), expense.getCurrency());
        log.info("Expense deleted [id={}, userId={}]", expenseId, userId);
    }

    /**
     * Get an expense.
     *
     * @param expenseId the expense
     * @return the expense
     */
    @Transactional(readOnly = true)
    public ExpenseResponse get(UUID expenseId) {
        return toResponse(find(expenseId));
    }

    /**
     * Get a page of a plan's expenses, the newest first.
     *
     * @param planId the plan
     * @param filter the cursor and page size
     * @return a page of expenses
     */
    @Transactional(readOnly = true)
    public CursorPaginated<ExpenseResponse> getForPlan(UUID planId, CursorPaginationFilter filter) {
        tripAccess.require(planId);
        PageCursor cursor = PageCursor.decode(filter.getCursor(), 2);
        boolean isFirst = cursor == null;
        List<Expense> found = expenseRepository.findPage(planId, isFirst,
                isFirst ? PageCursor.FIRST_INSTANT : cursor.instantAt(0),
                isFirst ? PageCursor.FIRST_ID : cursor.uuidAt(1), filter.toLimit());
        return CursorPaginated.of(found, filter.getLimit(),
                expense -> PageCursor.of(expense.getCreatedAt(), expense.getId()),
                expenses -> expenses.stream().map(ExpenseService::toResponse).toList());
    }

    /**
     * Find a live expense.
     *
     * @param expenseId the expense
     * @return the expense, or empty
     */
    @Transactional(readOnly = true)
    public Optional<Expense> findLive(UUID expenseId) {
        return expenseId == null ? Optional.empty() : expenseRepository.findByIdAndDeletedAtIsNull(expenseId);
    }

    // The payer and everyone with a part must travel on the plan now, or already be in the expense.
    private void apply(Expense expense, ExpenseRequest request, ExpenseTripPlan plan, Set<UUID> already) {
        String currency = request.getCurrency().toUpperCase(Locale.ROOT);
        if (!currencyRepository.existsByCodeAndDisabledAtIsNullAndDeletedAtIsNull(currency)) {
            throw new BusinessRuleException(ExpenseErrorCodes.CURRENCY_NOT_ACTIVE,
                    "%s is not an active currency".formatted(currency));
        }
        Set<UUID> travellers = new HashSet<>(tripAccess.travellers(plan));
        travellers.addAll(already);
        if (!travellers.contains(request.getPaidBy())) {
            throw new BusinessRuleException(ExpenseErrorCodes.NOT_A_TRAVELLER, "The payer doesn't travel on this trip");
        }
        List<SplitCalculator.Input> inputs = request.getShares().stream()
                .map(share -> new SplitCalculator.Input(share.getUserId(), share.getAmountMinor(), share.getWeight()))
                .toList();
        if (inputs.stream().anyMatch(input -> !travellers.contains(input.userId()))) {
            throw new BusinessRuleException(ExpenseErrorCodes.NOT_A_TRAVELLER,
                    "Everyone with a part must travel on this trip");
        }
        List<SplitCalculator.Part> parts = SplitCalculator.split(request.getSplitType(), request.getAmountMinor(),
                inputs);
        expense.setPaidBy(request.getPaidBy());
        expense.setTitle(request.getTitle().strip());
        expense.setCategory(request.getCategory());
        expense.setAmountMinor(request.getAmountMinor());
        expense.setCurrency(currency);
        expense.setSpentOn(request.getSpentOn());
        expense.setSplitType(request.getSplitType());
        expense.setNote(request.getNote() == null || request.getNote().isBlank() ? null : request.getNote().strip());
        for (SplitCalculator.Part part : parts) {
            ExpenseShare share = new ExpenseShare();
            share.setExpense(expense);
            share.setUserId(part.userId());
            share.setAmountMinor(part.amountMinor());
            share.setWeight(part.weight());
            expense.getShares().add(share);
        }
    }

    private ExpenseTripPlan requireOpen(UUID planId) {
        ExpenseTripPlan plan = tripAccess.require(planId);
        if (!tripAccess.isOpen(plan)) {
            throw new BusinessRuleException(ExpenseErrorCodes.PLAN_READ_ONLY,
                    "The trip's expenses can no longer change");
        }
        return plan;
    }

    private Expense find(UUID expenseId) {
        return expenseRepository.findByIdAndDeletedAtIsNull(expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense with id=%s not found".formatted(expenseId)));
    }

    static ExpenseResponse toResponse(Expense expense) {
        return new ExpenseResponse(expense.getId(), expense.getPlanId(), expense.getCreatedBy(), expense.getPaidBy(),
                expense.getTitle(), expense.getCategory(), expense.getAmountMinor(), expense.getCurrency(),
                expense.getSpentOn(), expense.getSplitType(), expense.getShares().stream()
                .map(share -> new ExpenseResponse.Share(share.getUserId(), share.getAmountMinor(), share.getWeight()))
                .toList(), expense.getNote(), expense.getCreatedAt(), expense.getUpdatedAt());
    }
}
