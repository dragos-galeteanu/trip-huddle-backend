package com.triphuddle.api.expense.security;

import com.triphuddle.api.expense.entity.Expense;
import com.triphuddle.api.expense.entity.ExpenseTripPlan;
import com.triphuddle.api.expense.service.ExpenseService;
import com.triphuddle.api.expense.service.SettlementService;
import com.triphuddle.api.expense.service.TripAccess;
import com.triphuddle.common.security.BaseAuthorizationPolicy;
import com.triphuddle.common.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * A trip's travellers read its expenses, and so does anyone who left but paid, owes or settled; staff read every
 * trip's. Travellers record expenses; the creator, the payer or a group admin changes or deletes one.
 */
@Component("ExpensePolicy")
@RequiredArgsConstructor
public class ExpenseAuthorizationPolicy implements BaseAuthorizationPolicy<Void, Void, UUID> {

    private final TripAccess tripAccess;
    private final ExpenseService expenseService;
    private final SettlementService settlementService;

    /**
     * Check if the user may read a trip's expenses, balances and settlements.
     *
     * @param authentication the caller
     * @param planId the plan
     * @return true for its travellers, those involved, and staff
     */
    public boolean canRead(Authentication authentication, UUID planId) {
        if (isAdminOrSupportOrInspector(authentication)) {
            return true;
        }
        Optional<UUID> userId = userIdOf(authentication);
        return userId.isPresent() && tripAccess.find(planId).map(plan -> tripAccess.canRead(plan, userId.get()))
                .orElse(false);
    }

    /**
     * Check if the user may record an expense, settle or remind on a trip: one of its travellers, or someone who
     * left but is involved. Whether the trip can still change is the service's to say.
     *
     * @param authentication the caller
     * @param planId the plan
     * @return true for them
     */
    public boolean canWrite(Authentication authentication, UUID planId) {
        Optional<UUID> userId = userIdOf(authentication);
        return userId.isPresent() && tripAccess.find(planId).map(plan -> tripAccess.canRead(plan, userId.get()))
                .orElse(false);
    }

    /**
     * Check if the user may record an expense on a trip: one of its current travellers.
     *
     * @param authentication the caller
     * @param planId the plan
     * @return true for a traveller
     */
    public boolean canRecordExpense(Authentication authentication, UUID planId) {
        Optional<UUID> userId = userIdOf(authentication);
        return userId.isPresent() && tripAccess.find(planId)
                .map(plan -> tripAccess.isTraveller(plan, userId.get())).orElse(false);
    }

    /**
     * Check if the user may read an expense.
     *
     * @param authentication the caller
     * @param expenseId the expense
     * @return true for whoever may read its trip
     */
    public boolean canReadExpense(Authentication authentication, UUID expenseId) {
        return expenseService.findLive(expenseId).map(expense -> canRead(authentication, expense.getPlanId()))
                .orElse(isAdminOrSupportOrInspector(authentication));
    }

    /**
     * Check if the user may change or delete an expense: its creator, its payer, or an admin of the trip's group.
     *
     * @param authentication the caller
     * @param expenseId the expense
     * @return true for them
     */
    public boolean canChangeExpense(Authentication authentication, UUID expenseId) {
        Optional<UUID> userId = userIdOf(authentication);
        Optional<Expense> expense = expenseService.findLive(expenseId);
        if (userId.isEmpty() || expense.isEmpty()) {
            return false;
        }
        UUID user = userId.get();
        Optional<ExpenseTripPlan> plan = tripAccess.find(expense.get().getPlanId());
        return plan.isPresent() && (expense.get().getCreatedBy().equals(user) || expense.get().getPaidBy().equals(user)
                || tripAccess.isGroupAdmin(plan.get(), user));
    }

    /**
     * Check if the user may delete a settlement: whoever recorded it, or an admin of the trip's group.
     *
     * @param authentication the caller
     * @param settlementId the settlement
     * @return true for them
     */
    public boolean canDeleteSettlement(Authentication authentication, UUID settlementId) {
        Optional<UUID> userId = userIdOf(authentication);
        return userId.isPresent() && settlementService.findLive(settlementId).map(settlement ->
                settlement.getRecordedBy().equals(userId.get()) || tripAccess.find(settlement.getPlanId())
                        .map(plan -> tripAccess.isGroupAdmin(plan, userId.get())).orElse(false)).orElse(false);
    }

    /**
     * Check if the user may see where they stand across their trips.
     *
     * @param authentication the caller
     * @return true if they are signed in
     */
    public boolean canGetSummary(Authentication authentication) {
        return userIdOf(authentication).isPresent();
    }

    @Override
    public boolean canCreate(Authentication authentication, Void request) {
        return false;
    }

    @Override
    public boolean canGetById(Authentication authentication, UUID id) {
        return canReadExpense(authentication, id);
    }

    @Override
    public boolean canGetAll(Authentication authentication) {
        return false;
    }

    @Override
    public boolean canUpdate(Authentication authentication, Void request) {
        return false;
    }

    @Override
    public boolean canDelete(Authentication authentication, UUID id) {
        return canChangeExpense(authentication, id);
    }

    @Override
    public boolean canDisable(Authentication authentication) {
        return false;
    }

    private Optional<UUID> userIdOf(Authentication authentication) {
        if (!isAuthenticated(authentication)) {
            return Optional.empty();
        }
        try {
            return Optional.of(SecurityUtils.extractUserId(authentication));
        } catch (RuntimeException e) {
            // A token without a platform userId belongs to nobody.
            return Optional.empty();
        }
    }
}
