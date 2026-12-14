package com.vaultbank.account;

import com.vaultbank.account.dto.AccountResponse;
import com.vaultbank.account.dto.OpenAccountRequest;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Accounts", description = "Open and view your bank accounts")
@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    @Operation(summary = "Open a SAVINGS or CURRENT account")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse open(@AuthenticationPrincipal AuthenticatedUser me,
                                @Valid @RequestBody OpenAccountRequest request) {
        return accountService.open(me.id(), request);
    }

    @Operation(summary = "List your accounts (sortable by createdAt, balance, accountNumber, type)")
    @GetMapping
    public PageResponse<AccountResponse> list(@AuthenticationPrincipal AuthenticatedUser me,
                                              @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return accountService.listForUser(me.id(), pageable);
    }

    @Operation(summary = "Get one of your accounts with its current balance")
    @GetMapping("/{accountId}")
    public AccountResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable Long accountId) {
        return accountService.getForUser(me.id(), accountId);
    }
}
