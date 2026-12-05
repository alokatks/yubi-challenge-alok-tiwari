package com.yubi.bondpricing.batch;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Immutable batch pricing output preserving exact input ordering regardless of thread count.
 */
public record BatchPricingResult(
        BatchPricingMode mode,
        int threadsUsed,
        List<BatchBondResult> results
) {
    public String toCanonicalString() {
        StringBuilder sb = new StringBuilder(results.size() * 128);
        sb.append("mode=").append(mode).append('\n');
        for (BatchBondResult br : results) {
            sb.append(br.bondId()).append('|').append(br.cashFlowCount());
            for (ScenarioPrice sp : br.scenarios()) {
                sb.append('|')
                        .append(sp.yield().toPlainString()).append(':')
                        .append(sp.dirtyPrice().toPlainString()).append(':')
                        .append(sp.cleanPrice().toPlainString()).append(':')
                        .append(sp.accruedInterest().toPlainString());
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    public byte[] toCanonicalBytes() {
        return toCanonicalString().getBytes(StandardCharsets.UTF_8);
    }
}
