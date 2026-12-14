package com.vaultbank.credit;

import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.credit.dto.CreditScoreResponse;
import com.vaultbank.user.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Credit score", description = "Your score from the (mock) credit bureau")
@RestController
@RequestMapping("/api/v1/credit")
@RequiredArgsConstructor
public class CreditController {

    private final CreditBureauService bureau;
    private final UserRepository userRepository;

    @Operation(summary = "Your current credit score and band",
            description = "Mock bureau. Sandbox PANs: digits 0300-0900 give exactly that score (ABCDE0780F = 780).")
    @GetMapping("/score")
    public CreditScoreResponse myScore(@AuthenticationPrincipal AuthenticatedUser me) {
        String pan = userRepository.findById(me.id())
                .orElseThrow(() -> new ResourceNotFoundException("User", me.id())).getPan();
        CreditScore s = bureau.fetchScore(pan);
        return new CreditScoreResponse(s.score(), RiskBand.of(s.score()), s.missedPayments(), s.bureau(), s.asOf());
    }
}
