package com.triphuddle.common.exception;

/**
 * Exception thrown when a request was based on a version of a resource that has since changed.
 */
public class ConflictException extends RuntimeException {

    private final String code;

    public ConflictException(String message) {
        this(ErrorCodes.CONFLICT, message);
    }

    public ConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
