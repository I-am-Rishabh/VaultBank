package com.vaultbank.fd;

import com.vaultbank.common.config.BusinessDates;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.fd.dto.FdRateResponse;
import com.vaultbank.fd.dto.FdRateUpdateRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin FD operations: rate table edits and the maturity job trigger.
 * The /api/v1/admin/** URL rule already requires ADMIN; @PreAuthorize repeats it as defence in depth.
 */
@Tag(name = "Admin: fixed deposits")
@RestController
@RequestMapping("/api/v1/admin/fds")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class FdAdminController {

    private final FdMaturityJob maturityJob;
    private final FdRateService rateService;
    private final BusinessDates businessDates;

    @Operation(summary = "Change a rate slab (slab ids from GET /api/v1/fds/rates). Existing FDs keep their rate.")
    @PutMapping("/rates/{slabId}")
    public FdRateResponse updateRate(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long slabId,
                                     @Valid @RequestBody FdRateUpdateRequest request) {
        return rateService.updateRate(slabId, request.annualRate(), admin.id());
    }

    @Operation(summary = "Run the FD maturity job now",
            description = "asOf defaults to today. A future date needs DEMO_TIME_TRAVEL_ENABLED=true (demo only).")
    @PostMapping("/maturity-run")
    public FdMaturityJob.RunResult runMaturity(
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return maturityJob.run(businessDates.resolveJobDate(asOf), admin.id());
    }
}
