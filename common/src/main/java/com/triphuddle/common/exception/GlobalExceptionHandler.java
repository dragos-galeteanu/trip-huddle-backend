package com.triphuddle.common.exception;

import com.triphuddle.common.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Global exception handler for handling exceptions thrown by the application.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * Handle validation exceptions thrown by Spring MVC.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationExceptions(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });
        log.warn("Validation failed [path={}, errors={}]", request.getRequestURI(), errors);
        return answer(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, request, "Request validation failed",
                errors);
    }

    /**
     * Handle access denied exceptions thrown by Spring Security.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDeniedException(AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Access denied [path={}, user={}]", request.getRequestURI(), request.getUserPrincipal() != null ? request.getUserPrincipal().getName() : "anonymous");
        return answer(HttpStatus.FORBIDDEN, ErrorCodes.ACCESS_DENIED, request, "Access denied", null);
    }

    /**
     * Handle resource not found exceptions.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFoundException(ResourceNotFoundException ex, HttpServletRequest request) {
        log.warn("Resource not found [path={}, message={}]", request.getRequestURI(), ex.getMessage());
        return answer(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, request, ex.getMessage(), null);
    }

    /**
     * Handle invalid filter/sort expressions passed to a listing endpoint.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(InvalidFilterException.class)
    public ResponseEntity<ErrorResponse> handleInvalidFilterException(InvalidFilterException ex, HttpServletRequest request) {
        log.warn("Invalid filter [path={}, message={}]", request.getRequestURI(), ex.getMessage());
        return answer(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_FILTER, request, ex.getMessage(), null);
    }

    /**
     * Handle method argument type mismatch exceptions.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String message = "Invalid value '%s' for parameter '%s'".formatted(ex.getValue(), ex.getName());
        log.warn("Type mismatch [path={}, message={}]", request.getRequestURI(), message);
        return answer(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, request, message, null);
    }

    /**
     * Handle missing request header exceptions.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponse> handleMissingRequestHeaderException(MissingRequestHeaderException ex, HttpServletRequest request) {
        String message = "Required header '%s' is missing".formatted(ex.getHeaderName());
        log.warn("Missing request header [path={}, header={}]", request.getRequestURI(), ex.getHeaderName());
        return answer(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, request, message, null);
    }

    /**
     * Handle missing servlet request parameter exceptions.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingServletRequestParameterException(MissingServletRequestParameterException ex, HttpServletRequest request) {
        String message = "Required parameter '%s' is missing".formatted(ex.getParameterName());
        log.warn("Missing request parameter [path={}, parameter={}]", request.getRequestURI(), ex.getParameterName());
        return answer(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, request, message, null);
    }

    /**
     * Handle a request body that cannot be read: malformed JSON, or a value of the wrong type such as an unknown
     * enum constant.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleHttpMessageNotReadableException(HttpMessageNotReadableException ex,
                                                                               HttpServletRequest request) {
        // The parser's own message names internals and can echo the input, so it stays in the log.
        log.warn("Unreadable request body [path={}, reason={}]", request.getRequestURI(), ex.getMostSpecificCause()
                .getMessage());
        return answer(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, request,
                "The request body is malformed or has a value of the wrong type", null);
    }

    /**
     * Handle a request based on a version of a resource that has since changed.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflictException(ConflictException ex, HttpServletRequest request) {
        log.warn("Conflict [path={}, message={}]", request.getRequestURI(), ex.getMessage());
        return answer(HttpStatus.CONFLICT, ex.getCode(), request, ex.getMessage(), null);
    }

    /**
     * Handle too many requests exceptions.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ErrorResponse> handleTooManyRequestsException(TooManyRequestsException ex, HttpServletRequest request) {
        log.warn("Rate limit exceeded [path={}, message={}]", request.getRequestURI(), ex.getMessage());
        return answer(HttpStatus.TOO_MANY_REQUESTS, ex.getCode(), request, ex.getMessage(), null);
    }

    /**
     * Handle a broken business rule: an {@link IllegalStateException}, with its code when it is a
     * {@link BusinessRuleException}.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalStateException(IllegalStateException ex, HttpServletRequest request) {
        log.warn("Business rule violation [path={}, message={}]", request.getRequestURI(), ex.getMessage());
        String code = ex instanceof BusinessRuleException rule ? rule.getCode() : ErrorCodes.RULE_BROKEN;
        return answer(HttpStatus.UNPROCESSABLE_ENTITY, code, request, ex.getMessage(), null);
    }

    /**
     * Handle a write the database refused, which for these tables means a unique constraint that the
     * service's own check did not catch because another transaction won the race.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolationException(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Data integrity violation [path={}, message={}]", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return answer(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.ALREADY_EXISTS, request,
                "The request conflicts with data that already exists", null);
    }

    /**
     * Handle no resource found exceptions.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFoundException(NoResourceFoundException ex, HttpServletRequest request) {
        log.debug("No resource found [path={}]", request.getRequestURI());
        return answer(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, request, "No resource found at " + request.getRequestURI(), null);
    }

    /**
     * Handle all other exceptions.
     * @param ex the exception
     * @param request the HTTP request
     * @return the error response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGlobalException(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception [path={}, type={}]", request.getRequestURI(), ex.getClass().getSimpleName(), ex);
        return answer(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.INTERNAL_ERROR, request,
                "An unexpected error occurred. If this persists, please contact support.", null);
    }

    // One shape for every error answer.
    private static ResponseEntity<ErrorResponse> answer(HttpStatus status, String code, HttpServletRequest request,
                                                        String message, Map<String, String> validationErrors) {
        return new ResponseEntity<>(new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), code,
                request.getRequestURI(), message, validationErrors), status);
    }
}
