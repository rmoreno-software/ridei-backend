package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.ridei.sessions.domain.exception.CatalogMismatchException;
import com.ridei.sessions.domain.exception.GateAlreadyExistsException;
import com.ridei.sessions.domain.exception.GateDirectionDecidedException;
import com.ridei.sessions.domain.exception.GateDirectionRequiredException;
import com.ridei.sessions.domain.exception.GateProposalsDisabledException;
import com.ridei.sessions.domain.exception.LayoutRequiredException;
import com.ridei.sessions.domain.exception.NoGateProposalException;
import com.ridei.sessions.domain.exception.NotATrailNetworkException;
import com.ridei.sessions.domain.exception.NotAvailableForTimingModelException;
import com.ridei.sessions.domain.exception.NoticeNotFoundException;
import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;
import com.ridei.sessions.domain.exception.LapNotFoundException;
import com.ridei.sessions.domain.exception.LayoutNotFoundException;
import com.ridei.sessions.domain.exception.LayoutNotTimeableException;
import com.ridei.sessions.domain.exception.ManualLapTimeIdConflictException;
import com.ridei.sessions.domain.exception.ManualLapTimeNotFoundException;
import com.ridei.sessions.domain.exception.MotorbikeNotFoundException;
import com.ridei.sessions.domain.exception.NoValidLapsException;
import com.ridei.sessions.domain.exception.SessionHasNoSamplesException;
import com.ridei.sessions.domain.exception.SessionIdConflictException;
import com.ridei.sessions.domain.exception.SessionNotFoundException;
import com.ridei.sessions.infrastructure.adapter.in.rest.exception.ApiError;
import com.ridei.sessions.infrastructure.adapter.out.http.UpstreamUnauthorizedException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        List<String> details = ex.getBindingResult().getFieldErrors().stream().map(FieldError::getDefaultMessage).toList();
        return status(HttpStatus.BAD_REQUEST, new ApiError(400, "Validation failed", "One or more fields are invalid", details));
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception ex) {
        return error(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleMalformedJson(HttpMessageNotReadableException ex) {
        return error(HttpStatus.BAD_REQUEST, "Malformed request body");
    }

    @ExceptionHandler({SessionNotFoundException.class, LapNotFoundException.class, ManualLapTimeNotFoundException.class})
    public ResponseEntity<ApiError> handleNotFound(RuntimeException ex) {
        return error(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    /** Errors amb {@code code} (contracte sesiones-enduro §3). */
    private static final Map<Class<? extends RuntimeException>, Coded> CODED = Map.ofEntries(
        Map.entry(GateAlreadyExistsException.class, new Coded(HttpStatus.CONFLICT, "GATE_ALREADY_EXISTS")),
        Map.entry(NoGateProposalException.class, new Coded(HttpStatus.CONFLICT, "NO_GATE_PROPOSAL")),
        Map.entry(NotATrailNetworkException.class, new Coded(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_A_TRAIL_NETWORK")),
        Map.entry(GateProposalsDisabledException.class, new Coded(HttpStatus.UNPROCESSABLE_ENTITY, "GATE_PROPOSALS_DISABLED")),
        Map.entry(GateDirectionRequiredException.class, new Coded(HttpStatus.UNPROCESSABLE_ENTITY, "GATE_DIRECTION_REQUIRED")),
        Map.entry(GateDirectionDecidedException.class, new Coded(HttpStatus.UNPROCESSABLE_ENTITY, "GATE_DIRECTION_DECIDED")),
        Map.entry(CatalogMismatchException.class, new Coded(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_MISMATCH")),
        Map.entry(LayoutRequiredException.class, new Coded(HttpStatus.UNPROCESSABLE_ENTITY, "LAYOUT_REQUIRED")),
        Map.entry(NotAvailableForTimingModelException.class, new Coded(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_AVAILABLE_FOR_TIMING_MODEL")),
        Map.entry(SessionHasNoSamplesException.class, new Coded(HttpStatus.UNPROCESSABLE_ENTITY, "SESSION_HAS_NO_SAMPLES")));

    private record Coded(HttpStatus status, String code) {}

    @ExceptionHandler({GateAlreadyExistsException.class, NoGateProposalException.class, NotATrailNetworkException.class,
        GateProposalsDisabledException.class, GateDirectionRequiredException.class, GateDirectionDecidedException.class,
        CatalogMismatchException.class, LayoutRequiredException.class, NotAvailableForTimingModelException.class,
        SessionHasNoSamplesException.class, NoticeNotFoundException.class})
    public ResponseEntity<ApiError> handleDomain(RuntimeException ex) {
        Coded coded = CODED.get(ex.getClass());
        if (coded == null) return error(HttpStatus.NOT_FOUND, ex.getMessage());
        return coded(coded.status(), coded.code(), ex);
    }

    @ExceptionHandler({LayoutNotFoundException.class, MotorbikeNotFoundException.class, LayoutNotTimeableException.class, NoValidLapsException.class})
    public ResponseEntity<ApiError> handleUnprocessable(RuntimeException ex) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
    }

    @ExceptionHandler({SessionIdConflictException.class, ManualLapTimeIdConflictException.class, ObjectOptimisticLockingFailureException.class})
    public ResponseEntity<ApiError> handleConflict(RuntimeException ex) {
        return error(HttpStatus.CONFLICT, ex instanceof ObjectOptimisticLockingFailureException ? "The session was modified concurrently, please retry" : ex.getMessage());
    }

    @ExceptionHandler(UpstreamUnauthorizedException.class)
    public ResponseEntity<ApiError> handleUpstreamUnauthorized(UpstreamUnauthorizedException ex) {
        return error(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(ExternalServiceUnavailableException.class)
    public ResponseEntity<ApiError> handleUnavailable(ExternalServiceUnavailableException ex) {
        log.warn("Upstream unavailable: {}", ex.getMessage(), ex.getCause());
        return error(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String message) {
        return status(status, new ApiError(status.value(), status.getReasonPhrase(), message));
    }

    private static ResponseEntity<ApiError> status(HttpStatus status, ApiError body) {
        return ResponseEntity.status(status).body(body);
    }

    private static ResponseEntity<ApiError> coded(HttpStatus status, String code, RuntimeException ex) {
        return ResponseEntity.status(status).body(ApiError.withCode(status.value(), status.getReasonPhrase(), code, ex.getMessage()));
    }
}
