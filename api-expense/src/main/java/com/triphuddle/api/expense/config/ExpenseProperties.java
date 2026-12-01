package com.triphuddle.api.expense.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.expense}.
 *
 * @param retentionDays how long a disabled or deleted group's expenses stay readable before they are removed
 * @param planUrl the plan's page in the frontend, linked from pushes; {@code {planId}} is replaced
 */
@ConfigurationProperties(prefix = "app.expense")
public record ExpenseProperties(int retentionDays, String planUrl) {

    public ExpenseProperties {
        retentionDays = retentionDays <= 0 ? 365 : retentionDays;
        planUrl = planUrl == null || planUrl.isBlank() ? "http://localhost:3000/trips/{planId}" : planUrl;
    }
}
