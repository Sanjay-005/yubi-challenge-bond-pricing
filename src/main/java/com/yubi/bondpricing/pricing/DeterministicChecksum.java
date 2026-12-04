package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.BondTermSheet;
import com.yubi.bondpricing.domain.MarketDataSnapshot;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Produces deterministic SHA-256 fingerprints of valuation inputs for audit verification.
 */
public final class DeterministicChecksum {

    private DeterministicChecksum() {
    }

    public static String sha256(BondTermSheet termSheet, MarketDataSnapshot marketData) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String payload = termSheet.bondId() + "|"
                    + termSheet.faceValue().stripTrailingZeros().toPlainString() + "|"
                    + termSheet.annualCouponRate().stripTrailingZeros().toPlainString() + "|"
                    + termSheet.issueDate() + "|"
                    + termSheet.maturityDate() + "|"
                    + termSheet.frequency() + "|"
                    + termSheet.dayCountConvention() + "|"
                    + termSheet.businessDayConvention() + "|"
                    + termSheet.stubConvention() + "|"
                    + termSheet.calendarCode() + "|"
                    + marketData.valuationDate() + "|"
                    + (marketData.yieldCurve() != null ? marketData.yieldCurve().curveId() : "NO_CURVE") + "|"
                    + marketData.creditSpreadBps().stripTrailingZeros().toPlainString() + "|"
                    + marketData.liquiditySpreadBps().stripTrailingZeros().toPlainString() + "|"
                    + (marketData.quotedYield() != null ? marketData.quotedYield().stripTrailingZeros().toPlainString() : "NO_YIELD");
            byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}
