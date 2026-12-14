package com.vaultbank.credit;

/**
 * The bank's view of a credit bureau. Loans depend only on this interface; the mock is one
 * implementation, and a real bureau adapter would be another, selected by configuration.
 */
public interface CreditBureauService {

    /** The current report for a PAN, creating one on first enquiry. */
    CreditScore fetchScore(String pan);

    /**
     * Reports a missed EMI. A real bureau lowers the score in its next monthly refresh;
     * the mock lowers it immediately, so the effect is visible in a demo.
     */
    CreditScore reportMissedPayment(String pan);
}
