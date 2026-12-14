package com.vaultbank.ledger;

import com.vaultbank.account.AccountRepository;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Resolves internal account ids once and caches them (they never change after migration). */
@Component
@RequiredArgsConstructor
public class SystemAccounts {

    private final AccountRepository accountRepository;
    private final Map<SystemAccount, Long> ids = new ConcurrentHashMap<>();

    public Long idOf(SystemAccount account) {
        return ids.computeIfAbsent(account, a -> accountRepository.findIdByAccountNumber(a.accountNumber())
                .orElseThrow(() -> new IllegalStateException("System account missing: " + a.accountNumber())));
    }
}
