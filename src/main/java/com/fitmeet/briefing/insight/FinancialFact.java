package com.fitmeet.briefing.insight;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Values are normalized in source currency, with original literal and context retained. */
public record FinancialFact(String id, String metric, BigDecimal value, String unit,
        LocalDate start, LocalDate end, String basis, String segment, String rawValue, String location) {
    public FinancialFact {
        if (id == null || metric == null || value == null || end == null || unit == null
                || start != null && start.isAfter(end)) throw new IllegalArgumentException("Invalid financial fact");
    }
}
