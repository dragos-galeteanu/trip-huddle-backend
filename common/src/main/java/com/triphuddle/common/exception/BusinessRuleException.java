package com.triphuddle.common.exception;

/**
 * A request that breaks a business rule, answered with 422 and a code clients can branch on. It is an
 * {@link IllegalStateException}, so code that catches those still catches it.
 */
public class BusinessRuleException extends IllegalStateException {

    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
