package com.fitmeet.briefing.insight;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Values are normalized in source currency, with original literal and context retained. */
public record FinancialFact(String id, String metric, BigDecimal value, String unit,
        LocalDate start, LocalDate end, String basis, String segment, String rawValue, String location,
        String kind, String qualifier, String excerpt) {
    public FinancialFact(String id, String metric, BigDecimal value, String unit, LocalDate start, LocalDate end,
            String basis, String segment, String rawValue, String location) {
        this(id,metric,value,unit,start,end,basis,segment,rawValue,location,"ACTUAL","EXACT",location + ": " + rawValue);
    }
    public FinancialFact {
        if (id == null || metric == null || value == null || end == null || unit == null
                || start != null && start.isAfter(end) || !java.util.Set.of("ACTUAL","GUIDANCE").contains(kind)
                || !java.util.Set.of("EXACT","APPROXIMATE","GREATER_THAN").contains(qualifier)
                || excerpt == null || excerpt.isBlank()) throw new IllegalArgumentException("Invalid financial fact");
    }
}
