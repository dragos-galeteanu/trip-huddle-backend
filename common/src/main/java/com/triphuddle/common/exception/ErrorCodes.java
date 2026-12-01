package com.triphuddle.common.exception;

/**
 * The codes every service answers with when nothing more specific applies. Services add their own codes to
 * {@link BusinessRuleException}, {@link ConflictException} and {@link TooManyRequestsException}.
 */
public final class ErrorCodes {

    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String MALFORMED_REQUEST = "MALFORMED_REQUEST";
    public static final String INVALID_FILTER = "INVALID_FILTER";
    public static final String ACCESS_DENIED = "ACCESS_DENIED";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String CONFLICT = "CONFLICT";
    public static final String RULE_BROKEN = "RULE_BROKEN";
    public static final String ALREADY_EXISTS = "ALREADY_EXISTS";
    public static final String TOO_MANY_REQUESTS = "TOO_MANY_REQUESTS";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private ErrorCodes() {
    }
}
