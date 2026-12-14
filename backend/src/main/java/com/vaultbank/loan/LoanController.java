package com.vaultbank.loan;

import com.vaultbank.common.idempotency.IdempotentResult;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.loan.dto.LoanApplicationRequest;
import com.vaultbank.loan.dto.LoanPreviewResponse;
import com.vaultbank.loan.dto.LoanProductResponse;
import com.vaultbank.loan.dto.LoanResponse;
import com.vaultbank.loan.dto.LoanScheduleResponse;
import com.vaultbank.transaction.TransactionController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Loans", description = "Products, eligibility preview with schedule, apply, accept (disbursal)")
@RestController
@RequestMapping("/api/v1/loans")
@RequiredArgsConstructor
public class LoanController {

    private final LoanService loanService;
    private final LoanProductService productService;

    @Operation(summary = "Loan products with base rate and limits")
    @GetMapping("/products")
    public List<LoanProductResponse> products() {
        return productService.list();
    }

    @Operation(summary = "Eligibility, rate, EMI and full amortization schedule, before applying (nothing is booked)")
    @GetMapping("/preview")
    public LoanPreviewResponse preview(@AuthenticationPrincipal AuthenticatedUser me,
                                       @RequestParam LoanType loanType,
                                       @RequestParam @DecimalMin("1000.00") @DecimalMax("100000000.00")
                                       @Digits(integer = 9, fraction = 2) BigDecimal amount,
                                       @RequestParam @Min(1) @Max(360) int tenureMonths) {
        return loanService.preview(me.id(), loanType, amount, tenureMonths);
    }

    @Operation(summary = "Apply for a loan; decided immediately (APPROVED, UNDER_REVIEW or REJECTED with reasons)")
    @PostMapping
    public ResponseEntity<LoanResponse> apply(@AuthenticationPrincipal AuthenticatedUser me,
                                              @RequestHeader(TransactionController.IDEMPOTENCY_KEY_HEADER)
                                              @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String idempotencyKey,
                                              @Valid @RequestBody LoanApplicationRequest request) {
        return respond(HttpStatus.CREATED, loanService.apply(me.id(), request, idempotencyKey));
    }

    @Operation(summary = "List your loans, optionally by status (sortable by createdAt, principal)")
    @GetMapping
    public PageResponse<LoanResponse> list(@AuthenticationPrincipal AuthenticatedUser me,
                                           @RequestParam(required = false) LoanStatus status,
                                           @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return loanService.list(me.id(), status, pageable);
    }

    @Operation(summary = "One of your loans")
    @GetMapping("/{loanId}")
    public LoanResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long loanId) {
        return loanService.get(me.id(), loanId);
    }

    @Operation(summary = "Amortization schedule: projected before disbursal, with payment status after")
    @GetMapping("/{loanId}/schedule")
    public LoanScheduleResponse schedule(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long loanId) {
        return loanService.schedule(me.id(), loanId);
    }

    @Operation(summary = "Accept an APPROVED loan: the amount is credited and EMIs are scheduled")
    @PostMapping("/{loanId}/accept")
    public ResponseEntity<LoanResponse> accept(@AuthenticationPrincipal AuthenticatedUser me,
                                               @RequestHeader(TransactionController.IDEMPOTENCY_KEY_HEADER)
                                               @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String idempotencyKey,
                                               @PathVariable Long loanId) {
        return respond(HttpStatus.OK, loanService.accept(me.id(), loanId, idempotencyKey));
    }

    private static ResponseEntity<LoanResponse> respond(HttpStatus status, IdempotentResult<LoanResponse> result) {
        return ResponseEntity.status(status)
                .header(TransactionController.REPLAYED_HEADER, String.valueOf(result.replayed()))
                .body(result.value());
    }
}
