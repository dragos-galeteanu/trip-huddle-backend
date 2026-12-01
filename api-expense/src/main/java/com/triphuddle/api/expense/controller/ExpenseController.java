package com.triphuddle.api.expense.controller;

import com.triphuddle.api.expense.dto.BalancesResponse;
import com.triphuddle.api.expense.dto.ExpenseRequest;
import com.triphuddle.api.expense.dto.ExpenseResponse;
import com.triphuddle.api.expense.dto.ReminderRequest;
import com.triphuddle.api.expense.dto.SettlementRequest;
import com.triphuddle.api.expense.dto.SettlementResponse;
import com.triphuddle.api.expense.dto.SummaryResponse;
import com.triphuddle.api.expense.service.ExpenseService;
import com.triphuddle.api.expense.service.SettlementService;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.filter.CursorPaginationFilter;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * A trip's shared expenses, balances, settlements and reminders under {@code /api/v1/expenses}.
 */
@RestController
@RequestMapping("/api/v1/expenses")
@RequiredArgsConstructor
@Tag(name = "Expenses")
public class ExpenseController {

    private final ExpenseService expenseService;
    private final SettlementService settlementService;

    @GetMapping("/plans/{planId}/expenses")
    @Operation(summary = "Get a trip's expenses, the newest first")
    @PreAuthorize("@ExpensePolicy.canRead(authentication, #planId)")
    public ResponseEntity<CursorPaginated<ExpenseResponse>> expenses(@PathVariable UUID planId,
                                                                     @Valid @ModelAttribute CursorPaginationFilter filter) {
        return ResponseEntity.ok(expenseService.getForPlan(planId, filter));
    }

    @PostMapping("/plans/{planId}/expenses")
    @Operation(summary = "Record an expense")
    @PreAuthorize("@ExpensePolicy.canRecordExpense(authentication, #planId)")
    public ResponseEntity<ExpenseResponse> create(@PathVariable UUID planId, @Valid @RequestBody ExpenseRequest request,
                                                  Authentication authentication) {
        return new ResponseEntity<>(expenseService.create(planId, request,
                SecurityUtils.extractUserId(authentication)), HttpStatus.CREATED);
    }

    @GetMapping("/{expenseId}")
    @Operation(summary = "Get an expense")
    @PreAuthorize("@ExpensePolicy.canReadExpense(authentication, #expenseId)")
    public ResponseEntity<ExpenseResponse> get(@PathVariable UUID expenseId) {
        return ResponseEntity.ok(expenseService.get(expenseId));
    }

    @PutMapping("/{expenseId}")
    @Operation(summary = "Change an expense")
    @PreAuthorize("@ExpensePolicy.canChangeExpense(authentication, #expenseId)")
    public ResponseEntity<ExpenseResponse> update(@PathVariable UUID expenseId,
                                                  @Valid @RequestBody ExpenseRequest request,
                                                  Authentication authentication) {
        return ResponseEntity.ok(expenseService.update(expenseId, request,
                SecurityUtils.extractUserId(authentication)));
    }

    @DeleteMapping("/{expenseId}")
    @Operation(summary = "Delete an expense")
    @PreAuthorize("@ExpensePolicy.canChangeExpense(authentication, #expenseId)")
    public ResponseEntity<Void> delete(@PathVariable UUID expenseId, Authentication authentication) {
        expenseService.delete(expenseId, SecurityUtils.extractUserId(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/plans/{planId}/balances")
    @Operation(summary = "Get who owes whom on a trip, per currency")
    @PreAuthorize("@ExpensePolicy.canRead(authentication, #planId)")
    public ResponseEntity<BalancesResponse> balances(@PathVariable UUID planId) {
        return ResponseEntity.ok(settlementService.balances(planId));
    }

    @GetMapping("/plans/{planId}/settlements")
    @Operation(summary = "Get a trip's settlements, the newest first")
    @PreAuthorize("@ExpensePolicy.canRead(authentication, #planId)")
    public ResponseEntity<List<SettlementResponse>> settlements(@PathVariable UUID planId) {
        return ResponseEntity.ok(settlementService.getForPlan(planId));
    }

    @PostMapping("/plans/{planId}/settlements")
    @Operation(summary = "Record a settlement between two travellers")
    @PreAuthorize("@ExpensePolicy.canWrite(authentication, #planId)")
    public ResponseEntity<SettlementResponse> settle(@PathVariable UUID planId,
                                                     @Valid @RequestBody SettlementRequest request,
                                                     Authentication authentication) {
        return new ResponseEntity<>(settlementService.record(planId, request,
                SecurityUtils.extractUserId(authentication)), HttpStatus.CREATED);
    }

    @DeleteMapping("/settlements/{settlementId}")
    @Operation(summary = "Delete a settlement")
    @PreAuthorize("@ExpensePolicy.canDeleteSettlement(authentication, #settlementId)")
    public ResponseEntity<Void> deleteSettlement(@PathVariable UUID settlementId, Authentication authentication) {
        settlementService.delete(settlementId, SecurityUtils.extractUserId(authentication));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/plans/{planId}/reminders")
    @Operation(summary = "Remind a traveller that they owe you")
    @PreAuthorize("@ExpensePolicy.canWrite(authentication, #planId)")
    public ResponseEntity<Void> remind(@PathVariable UUID planId, @Valid @RequestBody ReminderRequest request,
                                       Authentication authentication) {
        settlementService.remind(planId, request, SecurityUtils.extractUserId(authentication));
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/me/summary")
    @Operation(summary = "Get where I stand on each trip, per currency")
    @PreAuthorize("@ExpensePolicy.canGetSummary(authentication)")
    public ResponseEntity<List<SummaryResponse>> summary(Authentication authentication) {
        return ResponseEntity.ok(settlementService.summary(SecurityUtils.extractUserId(authentication)));
    }
}
