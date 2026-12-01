package com.triphuddle.api.expense.entity;

/**
 * How an expense is split: in equal parts, by exact amounts, by shares, or by percentages.
 */
public enum SplitType {
    EQUAL,
    EXACT,
    SHARES,
    PERCENT
}
