package com.fitmeet.briefing.insight;

import java.util.*;
final class FinancialMetricLabels {
    private static final Map<String,String> LABELS=Map.ofEntries(Map.entry("revenue","매출"),Map.entry("gross_profit","매출총이익"),
        Map.entry("gross_margin","매출총이익률"),Map.entry("operating_income","영업이익"),Map.entry("operating_margin","영업이익률"),
        Map.entry("net_income","순이익"),Map.entry("eps_diluted","희석 주당순이익"),Map.entry("operating_cash_flow","영업현금흐름"),
        Map.entry("capital_expenditure","투자지출"),Map.entry("consumer_service_lines","Starlink 소비자 서비스 회선"),Map.entry("monthly_consumer_arpu","회선당 월평균 매출"));
    static String label(FinancialFact fact) {
        String segment=fact.segment().equals("CONSOLIDATED")?"":fact.segment().equals("SPACE")?"Space · ":fact.segment().equals("CONNECTIVITY")?"Connectivity · ":"SI · ";
        boolean cumulative=fact.start()!=null&&java.time.temporal.ChronoUnit.DAYS.between(fact.start(),fact.end())>100;
        return segment+(fact.metric().equals("ppe_cash_outflow")?"유형자산 취득 현금유출":LABELS.getOrDefault(fact.metric(),fact.metric()))+(cumulative?" (누적)":"");
    }
    static int priority(FinancialFact fact) {
        var order=List.of("revenue","gross_margin","operating_income","net_income","eps_diluted","operating_cash_flow","capital_expenditure","consumer_service_lines","monthly_consumer_arpu","operating_margin","gross_profit");
        int metric=order.indexOf(fact.metric());return (metric<0?99:metric)*10+(fact.basis().equals("NON_GAAP")?1:0);
    }
}
