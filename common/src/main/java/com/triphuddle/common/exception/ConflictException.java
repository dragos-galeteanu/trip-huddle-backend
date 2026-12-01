package com.triphuddle.common.exception;

/**
 * Exception thrown when a request was based on a version of a resource that has since changed.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
