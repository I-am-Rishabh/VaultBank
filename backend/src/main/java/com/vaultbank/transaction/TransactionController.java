package com.vaultbank.transaction;

import com.vaultbank.common.idempotency.IdempotentResult;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.ledger.TransactionType;
import com.vaultbank.transaction.dto.DepositRequest;
import com.vaultbank.transaction.dto.StatementEntryResponse;
import com.vaultbank.transaction.dto.TransactionResponse;
import com.vaultbank.transaction.dto.TransferRequest;
import com.vaultbank.transaction.dto.WithdrawRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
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

@Tag(name = "Transactions", description = "Deposit, withdraw, transfer and statements")
@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
public class TransactionController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";
    private static final String KEY_DOC = "Unique per logical operation (e.g. a UUID). Retrying with the same key never moves money twice.";

    private final TransactionService transactionService;
    private final TransactionHistoryService historyService;

    @Operation(summary = "Deposit money into one of your accounts")
    @PostMapping("/deposit")
    public ResponseEntity<TransactionResponse> deposit(
            @AuthenticationPrincipal AuthenticatedUser me,
            @Parameter(description = KEY_DOC) @RequestHeader(IDEMPOTENCY_KEY_HEADER)
            @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        return created(transactionService.deposit(me.id(), request, idempotencyKey));
    }

    @Operation(summary = "Withdraw money from one of your accounts")
    @PostMapping("/withdraw")
    public ResponseEntity<TransactionResponse> withdraw(
            @AuthenticationPrincipal AuthenticatedUser me,
            @Parameter(description = KEY_DOC) @RequestHeader(IDEMPOTENCY_KEY_HEADER)
            @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String idempotencyKey,
            @Valid @RequestBody WithdrawRequest request) {
        return created(transactionService.withdraw(me.id(), request, idempotencyKey));
    }

    @Operation(summary = "Transfer to your own account or another customer's account number",
            description = "Transfers to other customers count toward the daily limit; amounts above the review "
                    + "threshold are debited immediately and held (status PENDING_REVIEW) until an admin decides.")
    @PostMapping("/transfer")
    public ResponseEntity<TransactionResponse> transfer(
            @AuthenticationPrincipal AuthenticatedUser me,
            @Parameter(description = KEY_DOC) @RequestHeader(IDEMPOTENCY_KEY_HEADER)
            @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        return created(transactionService.transfer(me.id(), request, idempotencyKey));
    }

    @Operation(summary = "Statement lines across your accounts, filterable and paginated",
            description = "Sortable by createdAt or amount. Dates are inclusive, in bank time (IST).")
    @GetMapping
    public PageResponse<StatementEntryResponse> history(
            @AuthenticationPrincipal AuthenticatedUser me,
            @RequestParam(required = false) Long accountId,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return historyService.history(me.id(), accountId, type, from, to, pageable);
    }

    @Operation(summary = "One transaction by its reference")
    @GetMapping("/{reference}")
    public TransactionResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID reference) {
        return historyService.get(me.id(), reference);
    }

    /** A replay returns the same status and body as the original, plus a header saying it is a replay. */
    private static ResponseEntity<TransactionResponse> created(IdempotentResult<TransactionResponse> result) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(REPLAYED_HEADER, String.valueOf(result.replayed()))
                .body(result.value());
    }
}
