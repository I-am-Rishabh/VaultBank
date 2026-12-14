package com.vaultbank.credit;

import com.vaultbank.common.util.HashUtils;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A deterministic stand-in for a real credit bureau.
 * <ul>
 *   <li><b>Sandbox PANs</b> (like Stripe's test cards): if the four digits of a PAN are 0300 to 0900,
 *       that is the score. ABCDE0780F scores 780, ABCDE0640F scores 640. Testers can hit every
 *       eligibility band on purpose.</li>
 *   <li>Any other PAN: a score from a SHA-256 hash of the PAN, so it is stable across restarts
 *       and machines (no Random), yet spread across 300 to 900.</li>
 * </ul>
 * The first enquiry stores the report; later enquiries return the stored one, so penalties for
 * missed EMIs persist. To plug in a real bureau, implement {@link CreditBureauService} and make
 * that bean the one Spring injects (e.g. with @Primary or a @ConditionalOnProperty switch).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MockCreditBureauService implements CreditBureauService {

    static final String BUREAU = "MOCK_BUREAU";
    private static final Pattern PAN_DIGITS = Pattern.compile("^[A-Z]{5}(\\d{4})[A-Z]$");
    private static final int RANGE = CreditScore.MAX - CreditScore.MIN + 1; // 601 possible scores

    private final CreditReportRepository repository;
    private final CreditProperties properties;

    @Override
    @Transactional
    public CreditScore fetchScore(String pan) {
        repository.insertIfAbsent(pan, initialScore(pan), BUREAU);
        return require(pan);
    }

    @Override
    @Transactional
    public CreditScore reportMissedPayment(String pan) {
        repository.insertIfAbsent(pan, initialScore(pan), BUREAU);
        repository.applyMissedPayment(pan, properties.missedPaymentPenalty());
        CreditScore updated = require(pan);
        log.info("Missed payment reported for PAN ending {}: score now {}", pan.substring(pan.length() - 4), updated.score());
        return updated;
    }

    /** Pure and deterministic: the same PAN always starts with the same score. */
    static int initialScore(String pan) {
        Matcher m = PAN_DIGITS.matcher(pan);
        if (m.matches()) {
            int digits = Integer.parseInt(m.group(1));
            if (digits >= CreditScore.MIN && digits <= CreditScore.MAX) {
                return digits; // sandbox PAN
            }
        }
        long hash = Long.parseUnsignedLong(HashUtils.sha256Hex(pan).substring(0, 15), 16); // 60 bits, never negative
        return CreditScore.MIN + (int) (hash % RANGE);
    }

    private CreditScore require(String pan) {
        return repository.findScoreByPan(pan)
                .orElseThrow(() -> new IllegalStateException("Credit report missing right after insert"));
    }
}
