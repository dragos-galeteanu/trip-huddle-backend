package com.triphuddle.common.dto;

import java.time.Instant;
import java.util.Map;

/**
 * The body of every error answer.
 *
 * @param timestamp when the error happened
 * @param status the HTTP status code
 * @param error the HTTP status's reason phrase
 * @param code a stable code for clients to branch on, such as {@code QUOTA_USED_UP}; see {@code ErrorCodes}
 * @param path the path of the request
 * @param message what went wrong, in English, for people
 * @param validationErrors the message for each invalid field, or null
 */
public record ErrorResponse(
        Instant timestamp,
        Integer status,
        String error,
        String code,
        String path,
        String message,
        Map<String, String> validationErrors
) {
}
