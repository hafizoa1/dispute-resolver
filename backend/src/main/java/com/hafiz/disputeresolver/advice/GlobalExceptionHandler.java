package com.hafiz.disputeresolver.advice;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import com.hafiz.disputeresolver.exception.ConflictingNoticeException;
import com.hafiz.disputeresolver.exception.DefenceApprovalBlockedException;
import com.hafiz.disputeresolver.exception.DefenceApprovalNotFoundException;
import com.hafiz.disputeresolver.exception.DefenceContentChangedException;
import com.hafiz.disputeresolver.exception.DefenceEditConflictException;
import com.hafiz.disputeresolver.exception.DefenceNotSavedException;
import com.hafiz.disputeresolver.exception.DisputeNotFoundException;
import com.hafiz.disputeresolver.exception.EvidenceNotFoundException;
import com.hafiz.disputeresolver.exception.ProviderCaseIdInUseException;
import com.hafiz.disputeresolver.moniepoint.WebhookException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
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

    @ExceptionHandler(DefenceEditConflictException.class)
    public ProblemDetail handleDefenceEditConflict(DefenceEditConflictException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Defence changed elsewhere");
        return problem;
    }

    @ExceptionHandler(DefenceContentChangedException.class)
    public ProblemDetail handleDefenceContentChanged(DefenceContentChangedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Defence content changed");
        return problem;
    }

    @ExceptionHandler(ConflictingNoticeException.class)
    public ProblemDetail handleConflictingNotice(ConflictingNoticeException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Conflicting notice");
        problem.setProperty("disputeId", ex.getDisputeId());
        problem.setProperty("differences", ex.getDifferences());
        return problem;
    }

    @ExceptionHandler(ProviderCaseIdInUseException.class)
    public ProblemDetail handleProviderCaseIdInUse(ProviderCaseIdInUseException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Provider case ID in use");
        problem.setProperty("disputeId", ex.getDisputeId());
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

    // Spring converts path/query values before any controller runs, so a value of the wrong
    // type (e.g. /api/disputes/g) never reaches the code that would throw our own
    // not-found exceptions. Without this, the base class answers with internal wording:
    // "Failed to convert 'id' with value: 'g'".
    //
    // A malformed ID in the URL names a record that can't exist, so it gets exactly the
    // same 404 as an unknown ID, via the existing not-found handlers. Any other wrong-type
    // value (e.g. ?status=FOO) is bad input: a 400 that says which value was wrong.
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        String rawValue = String.valueOf(ex.getValue());
        if (ex instanceof MethodArgumentTypeMismatchException mismatch
                && mismatch.getParameter().hasParameterAnnotation(PathVariable.class)) {
            Optional<ProblemDetail> notFound = notFoundForPathId(mismatch.getName(), rawValue);
            if (notFound.isPresent()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(notFound.get());
            }
        }
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status,
                "'" + rawValue + "' is not a valid " + ex.getPropertyName() + ".");
        problem.setTitle("Invalid value");
        return ResponseEntity.status(status).headers(headers).body(problem);
    }

    // Path variable names used by the controllers: every "id" path variable is a dispute ID.
    private Optional<ProblemDetail> notFoundForPathId(String pathVariable, String rawValue) {
        return switch (pathVariable) {
            case "id", "disputeId" -> Optional.of(handleDisputeNotFound(new DisputeNotFoundException(rawValue)));
            case "evidenceId" -> Optional.of(handleEvidenceNotFound(new EvidenceNotFoundException(rawValue)));
            case "approvalId" ->
                    Optional.of(handleDefenceApprovalNotFound(new DefenceApprovalNotFoundException(rawValue)));
            default -> Optional.empty();
        };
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
