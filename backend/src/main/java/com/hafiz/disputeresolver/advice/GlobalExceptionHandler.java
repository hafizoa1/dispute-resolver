package com.hafiz.disputeresolver.advice;

import java.util.LinkedHashMap;
import java.util.Map;

import com.hafiz.disputeresolver.exception.DefenceApprovalBlockedException;
import com.hafiz.disputeresolver.exception.DefenceApprovalNotFoundException;
import com.hafiz.disputeresolver.exception.DefenceContentChangedException;
import com.hafiz.disputeresolver.exception.DefenceNotSavedException;
import com.hafiz.disputeresolver.exception.DisputeNotFoundException;
import com.hafiz.disputeresolver.exception.EvidenceNotFoundException;
import com.hafiz.disputeresolver.moniepoint.WebhookException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

// The base class already maps Spring MVC's own exceptions (bad JSON, type mismatches,
// missing params/parts, oversized uploads, unsupported methods) to ProblemDetail responses.
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(WebhookException.class)
    public ProblemDetail handleWebhook(WebhookException ex) {
        return ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
    }

    @ExceptionHandler(DisputeNotFoundException.class)
    public ProblemDetail handleDisputeNotFound(DisputeNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Dispute not found");
        return problem;
    }

    @ExceptionHandler(EvidenceNotFoundException.class)
    public ProblemDetail handleEvidenceNotFound(EvidenceNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Evidence not found");
        return problem;
    }

    @ExceptionHandler(DefenceNotSavedException.class)
    public ProblemDetail handleDefenceNotSaved(DefenceNotSavedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Defence not saved");
        return problem;
    }

    @ExceptionHandler(DefenceContentChangedException.class)
    public ProblemDetail handleDefenceContentChanged(DefenceContentChangedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Defence content changed");
        return problem;
    }

    @ExceptionHandler(DefenceApprovalBlockedException.class)
    public ProblemDetail handleDefenceApprovalBlocked(DefenceApprovalBlockedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
        problem.setTitle("Defence approval blocked");
        problem.setProperty("blockers", ex.getBlockers());
        return problem;
    }

    @ExceptionHandler(DefenceApprovalNotFoundException.class)
    public ProblemDetail handleDefenceApprovalNotFound(DefenceApprovalNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Defence approval not found");
        return problem;
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage()));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Request validation failed");
        problem.setTitle("Invalid request");
        problem.setProperty("errors", fieldErrors);
        return ResponseEntity.status(status).headers(headers).body(problem);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected error occurred");
        problem.setTitle("Internal server error");
        return problem;
    }
}
