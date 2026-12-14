package com.vaultbank.fd;

import com.vaultbank.common.idempotency.IdempotentResult;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.fd.dto.FdQuoteResponse;
import com.vaultbank.fd.dto.FdRateResponse;
import com.vaultbank.fd.dto.FdResponse;
import com.vaultbank.fd.dto.OpenFdRequest;
import com.vaultbank.fd.dto.PrematureWithdrawalQuote;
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

@Tag(name = "Fixed deposits", description = "Rates, maturity preview, open, list and premature withdrawal")
@RestController
@RequestMapping("/api/v1/fds")
@RequiredArgsConstructor
public class FdController {

    private final FdService fdService;
    private final FdRateService rateService;

    @Operation(summary = "Current FD interest rates by tenure slab (with the senior-citizen rate)")
    @GetMapping("/rates")
    public List<FdRateResponse> rates() {
        return rateService.listRates();
    }

    @Operation(summary = "Preview rate and maturity amount before opening (nothing is booked)")
    @GetMapping("/quote")
    public FdQuoteResponse quote(@AuthenticationPrincipal AuthenticatedUser me,
                                 @RequestParam @DecimalMin("1000.00") @DecimalMax("10000000.00")
                                 @Digits(integer = 8, fraction = 2) BigDecimal amount,
                                 @RequestParam @Min(6) @Max(60) int tenureMonths) {
        return fdService.quote(me.id(), amount, tenureMonths);
    }

    @Operation(summary = "Open an FD funded from one of your savings accounts")
    @PostMapping
    public ResponseEntity<FdResponse> open(@AuthenticationPrincipal AuthenticatedUser me,
                                           @RequestHeader(TransactionController.IDEMPOTENCY_KEY_HEADER)
                                           @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String idempotencyKey,
                                           @Valid @RequestBody OpenFdRequest request) {
        return respond(HttpStatus.CREATED, fdService.open(me.id(), request, idempotencyKey));
    }

    @Operation(summary = "List your FDs, optionally by status (sortable by createdAt, maturityDate, principal)")
    @GetMapping
    public PageResponse<FdResponse> list(@AuthenticationPrincipal AuthenticatedUser me,
                                         @RequestParam(required = false) FdStatus status,
                                         @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return fdService.list(me.id(), status, pageable);
    }

    @Operation(summary = "One of your FDs")
    @GetMapping("/{fdId}")
    public FdResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long fdId) {
        return fdService.get(me.id(), fdId);
    }

    @Operation(summary = "What closing this FD today would pay (reduced rate), before confirming")
    @GetMapping("/{fdId}/withdrawal-quote")
    public PrematureWithdrawalQuote withdrawalQuote(@AuthenticationPrincipal AuthenticatedUser me,
                                                    @PathVariable Long fdId) {
        return fdService.withdrawalQuote(me.id(), fdId);
    }

    @Operation(summary = "Close an FD before maturity; principal + reduced interest go to the linked savings account")
    @PostMapping("/{fdId}/withdraw")
    public ResponseEntity<FdResponse> withdraw(@AuthenticationPrincipal AuthenticatedUser me,
                                               @RequestHeader(TransactionController.IDEMPOTENCY_KEY_HEADER)
                                               @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String idempotencyKey,
                                               @PathVariable Long fdId) {
        return respond(HttpStatus.OK, fdService.withdrawPrematurely(me.id(), fdId, idempotencyKey));
    }

    private static ResponseEntity<FdResponse> respond(HttpStatus status, IdempotentResult<FdResponse> result) {
        return ResponseEntity.status(status)
                .header(TransactionController.REPLAYED_HEADER, String.valueOf(result.replayed()))
                .body(result.value());
    }
}
