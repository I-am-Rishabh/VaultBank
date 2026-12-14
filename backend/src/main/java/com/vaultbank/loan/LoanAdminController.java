package com.vaultbank.loan;

import com.vaultbank.common.config.BusinessDates;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.RemarksRequest;
import com.vaultbank.loan.dto.LoanProductResponse;
import com.vaultbank.loan.dto.LoanRateUpdateRequest;
import com.vaultbank.loan.dto.LoanResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin: loans")
@RestController
@RequestMapping("/api/v1/admin/loans")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class LoanAdminController {

    private final LoanReviewService reviewService;
    private final LoanEmiJob emiJob;
    private final LoanProductService productService;
    private final BusinessDates businessDates;

    @Operation(summary = "Loans by status (default: the UNDER_REVIEW queue, oldest first)")
    @GetMapping
    public PageResponse<LoanResponse> list(@RequestParam(defaultValue = "UNDER_REVIEW") LoanStatus status,
                                           @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return reviewService.byStatus(status, pageable);
    }

    @Operation(summary = "Approve a loan under review (the customer then accepts it to disburse)")
    @PostMapping("/{loanId}/approve")
    public LoanResponse approve(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long loanId,
                                @Valid @RequestBody RemarksRequest request) {
        return reviewService.approve(loanId, admin.id(), request.remarks());
    }

    @Operation(summary = "Reject a loan under review")
    @PostMapping("/{loanId}/reject")
    public LoanResponse reject(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long loanId,
                               @Valid @RequestBody RemarksRequest request) {
        return reviewService.reject(loanId, admin.id(), request.remarks());
    }

    @Operation(summary = "Run the EMI auto-debit job now",
            description = "asOf defaults to today. A future date needs DEMO_TIME_TRAVEL_ENABLED=true (demo only).")
    @PostMapping("/emi-run")
    public LoanEmiJob.RunResult runEmis(
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return emiJob.run(businessDates.resolveJobDate(asOf), admin.id());
    }

    @Operation(summary = "Change a loan product's base rate (applies to NEW applications only)")
    @PutMapping("/products/{loanType}")
    public LoanProductResponse updateBaseRate(@AuthenticationPrincipal AuthenticatedUser admin,
                                              @PathVariable LoanType loanType,
                                              @Valid @RequestBody LoanRateUpdateRequest request) {
        return productService.updateBaseRate(loanType, request.baseRate(), admin.id());
    }
}
