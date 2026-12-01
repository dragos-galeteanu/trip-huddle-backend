package com.triphuddle.common.exception;

/**
 * Exception thrown when the user has made too many requests in a short period of time.
 */
public class TooManyRequestsException extends RuntimeException {

    private final String code;

    public TooManyRequestsException(String message) {
        this(ErrorCodes.TOO_MANY_REQUESTS, message);
    }

    public TooManyRequestsException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
