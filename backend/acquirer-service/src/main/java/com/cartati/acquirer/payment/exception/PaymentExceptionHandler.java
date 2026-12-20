package com.cartati.acquirer.payment.exception;

import com.cartati.common.error.ErrorCode;
import com.cartati.common.error.Problem;
import com.cartati.common.logging.TransactionMdc;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Scoped to the payment module (ADR-0004): the merchant module has its own handler and error format.
@RestControllerAdvice(basePackages = "com.cartati.acquirer.payment")
public class PaymentExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(PaymentExceptionHandler::formatFieldError)
                .collect(Collectors.joining("; "));
        return toResponse(Problem.of(ErrorCode.VALIDATION_ERROR, detail)
                .withTransactionId(TransactionMdc.current()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ProblemDetail> handleIllegalArgument(IllegalArgumentException ex) {
        return toResponse(Problem.of(ErrorCode.VALIDATION_ERROR, ex.getMessage())
                .withTransactionId(TransactionMdc.current()));
    }

    @ExceptionHandler(PaymentNotFoundException.class)
    ResponseEntity<ProblemDetail> handleNotFound(PaymentNotFoundException ex) {
        return toResponse(Problem.of(ErrorCode.NOT_FOUND, ex.getMessage())
                .withTransactionId(TransactionMdc.current()));
    }

    @ExceptionHandler(PaymentUnauthenticatedException.class)
    ResponseEntity<ProblemDetail> handleUnauthenticated(PaymentUnauthenticatedException ex) {
        return toResponse(Problem.of(ErrorCode.UNAUTHENTICATED, ex.getMessage())
                .withTransactionId(TransactionMdc.current()));
    }

    @ExceptionHandler(PaymentForbiddenException.class)
    ResponseEntity<ProblemDetail> handleForbidden(PaymentForbiddenException ex) {
        return toResponse(Problem.of(ErrorCode.FORBIDDEN, ex.getMessage())
                .withTransactionId(TransactionMdc.current()));
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    ResponseEntity<ProblemDetail> handleIdempotencyConflict(IdempotencyConflictException ex) {
        return toResponse(Problem.of(ErrorCode.IDEMPOTENCY_CONFLICT, ex.getMessage())
                .withTransactionId(TransactionMdc.current()));
    }

    @ExceptionHandler(InvalidStatusTransitionException.class)
    ResponseEntity<ProblemDetail> handleInvalidStatusTransition(InvalidStatusTransitionException ex) {
        return toResponse(Problem.of(ErrorCode.INVALID_STATUS_TRANSITION, ex.getMessage())
                .withTransactionId(TransactionMdc.current()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        return toResponse(Problem.of(ErrorCode.INTERNAL_ERROR, "Unexpected error")
                .withTransactionId(TransactionMdc.current()));
    }

    private static ResponseEntity<ProblemDetail> toResponse(Problem p) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(p.status()), p.detail());
        body.setType(p.type());
        body.setTitle(p.title());
        body.setProperty("code", p.code());
        if (p.transactionId() != null) {
            body.setProperty("transactionId", p.transactionId());
        }
        return ResponseEntity.status(p.status())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    private static String formatFieldError(FieldError error) {
        // Do not include rejected values: they may contain PAN/CVV.
        return error.getField() + ": " + error.getDefaultMessage();
    }
}
