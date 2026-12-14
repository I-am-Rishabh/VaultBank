package com.vaultbank.transaction;

import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.RemarksRequest;
import com.vaultbank.transaction.dto.TransactionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin: transfer review", description = "High-value transfers held in suspense until approved")
@RestController
@RequestMapping("/api/v1/admin/transfers")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class TransferAdminController {

    private final TransferReviewService reviewService;

    @Operation(summary = "Transfers awaiting review, oldest first (sortable by createdAt, amount)")
    @GetMapping("/pending")
    public PageResponse<TransactionResponse> pending(@ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return reviewService.pendingReview(pageable);
    }

    @Operation(summary = "Approve: the held funds go to the beneficiary")
    @PostMapping("/{reference}/approve")
    public TransactionResponse approve(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID reference,
                                       @Valid @RequestBody RemarksRequest request) {
        return reviewService.approve(reference, admin.id(), request.remarks());
    }

    @Operation(summary = "Reject: the held funds go back to the sender")
    @PostMapping("/{reference}/reject")
    public TransactionResponse reject(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID reference,
                                      @Valid @RequestBody RemarksRequest request) {
        return reviewService.reject(reference, admin.id(), request.remarks());
    }
}
