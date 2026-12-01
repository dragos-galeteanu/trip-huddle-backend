package com.triphuddle.api.expense.dto;

import com.triphuddle.api.expense.entity.ExpenseCategory;
import com.triphuddle.api.expense.entity.SplitType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Request body for an expense; {@code clientRequestId} is needed to create one and ignored when changing it.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseRequest {

    @NotBlank
    @Size(max = 140)
    private String title;

    @NotNull
    private ExpenseCategory category;

    @NotNull
    @Positive
    private Long amountMinor;

    // An active ISO 4217 code, such as EUR.
    @NotBlank
    @Size(min = 3, max = 3)
    private String currency;

    @NotNull
    private LocalDate spentOn;

    @NotNull
    private UUID paidBy;

    @NotNull
    private SplitType splitType;

    @NotEmpty
    @Size(max = 50)
    @Valid
    private List<ShareRequest> shares = new ArrayList<>();

    @Size(max = 1000)
    private String note;

    private UUID clientRequestId;
}
