package com.fitmeet.briefing.insight;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.*;

/** The release's explicitly rounded narrative is one consistent source policy; do not mix in precise table values. */
final class CamtFinancialFacts {
    static List<FinancialFact> extract(String text) {
        var out=new ArrayList<FinancialFact>();
        var revenue=match("Revenues for the (first|second|third|fourth) quarter of (20\\d{2}) were \\$([0-9.]+) million\\.",text);
        if(!revenue.find()) return out;
        int quarter=quarter(revenue.group(1)),year=Integer.parseInt(revenue.group(2));
        LocalDate start=LocalDate.of(year,quarter*3-2,1),end=start.plusMonths(3).minusDays(1);
        add(out,"revenue",revenue.group(3),6,"USD",start,end,"GAAP","ACTUAL","EXACT",revenue.group(),"Financial Results / revenue sentence");
        var prior=match("^ This compares to (first|second|third|fourth) quarter (20\\d{2}) revenues of \\$([0-9.]+) million",text.substring(revenue.end()));
        if(prior.find()&&quarter(prior.group(1))==quarter&&Integer.parseInt(prior.group(2))==year-1)
            add(out,"revenue",prior.group(3),6,"USD",start.minusYears(1),end.minusYears(1),"GAAP","ACTUAL","EXACT",prior.group(),"Financial Results / comparative revenue sentence");
        var profit=match("(Gross profit|Operating income) on a (GAAP|non-GAAP) basis in the quarter totaled \\$([0-9.]+) million \\(([0-9.]+)% of revenues\\)[^.]{0,250}compared to \\$([0-9.]+) million \\(([0-9.]+)% of revenues\\) in the (first|second|third|fourth) quarter of (20\\d{2})",text);
        while(profit.find()) {
            if(quarter(profit.group(7))!=quarter||Integer.parseInt(profit.group(8))!=year-1) continue;
            String metric=profit.group(1).equalsIgnoreCase("Gross profit")?"gross_profit":"operating_income";
            String margin=metric.equals("gross_profit")?"gross_margin":"operating_margin";
            String basis=profit.group(2).equalsIgnoreCase("GAAP")?"GAAP":"NON_GAAP";
            for(int n=0;n<2;n++) {
                add(out,metric,profit.group(3+n*2),6,"USD",start.minusYears(n),end.minusYears(n),basis,"ACTUAL","EXACT",profit.group(),"Financial Results / "+basis+" "+metric+" sentence");
                var percent=new BigDecimal(profit.group(4+n*2));
                if(percent.signum()<0||percent.compareTo(new BigDecimal("100"))>0) throw new IllegalArgumentException("Invalid margin");
                add(out,margin,profit.group(4+n*2),0,"percent",start.minusYears(n),end.minusYears(n),basis,"ACTUAL","EXACT",profit.group(),"Financial Results / "+basis+" "+margin+" sentence");
            }
        }
        var net=match("Net income on a (GAAP|non-GAAP) basis in the quarter totaled \\$([0-9.]+) million, or \\$([0-9.]+) per diluted share,(?: an increase of [0-9.]+%,?)? compared to a (?:non-GAAP )?net (income|loss) of \\$([0-9.]+) million, or \\$([0-9.]+) per diluted share, in the (first|second|third|fourth) quarter of (20\\d{2})",text);
        while(net.find()) {
            if(quarter(net.group(7))!=quarter||Integer.parseInt(net.group(8))!=year-1) continue;
            String basis=net.group(1).equalsIgnoreCase("GAAP")?"GAAP":"NON_GAAP";
            for(int n=0;n<2;n++) {
                String sign=n==1&&net.group(4).equalsIgnoreCase("loss")?"-":"";
                add(out,"net_income",sign+net.group(n==0?2:5),6,"USD",start.minusYears(n),end.minusYears(n),basis,"ACTUAL","EXACT",net.group(),"Financial Results / "+basis+" net income sentence");
                add(out,"eps_diluted",sign+net.group(n==0?3:6),0,"USD_PER_SHARE",start.minusYears(n),end.minusYears(n),basis,"ACTUAL","EXACT",net.group(),"Financial Results / "+basis+" diluted EPS sentence");
            }
        }
        var cash=match("During the (first|second|third|fourth) quarter, the Company generated an operating cash flow of \\$([0-9.]+) million\\.",text);
        if(cash.find()&&quarter(cash.group(1))==quarter) add(out,"operating_cash_flow",cash.group(2),6,"USD",start,end,"GAAP","ACTUAL","EXACT",cash.group(),"Financial Results / quarterly operating cash flow");
        var outlook=match("Management expects continued growth in the (first|second|third|fourth) quarter with revenues of approximately \\$([0-9.]+) million",text);
        if(outlook.find()&&quarter(outlook.group(1))==quarter%4+1) {
            var next=start.plusMonths(3);
            add(out,"revenue",outlook.group(2),6,"USD",next,next.plusMonths(3).minusDays(1),"GAAP","GUIDANCE","APPROXIMATE",outlook.group(),"Forward-Looking Expectations / management quarterly revenue outlook");
        }
        var annual=match("full-year (20\\d{2}) revenue to approximately \\$([0-9.]+) million",text);
        while(annual.find()) add(out,"revenue",annual.group(2),6,"USD",LocalDate.of(Integer.parseInt(annual.group(1)),1,1),LocalDate.of(Integer.parseInt(annual.group(1)),12,31),"GAAP","GUIDANCE","APPROXIMATE",annual.group(),"Forward-Looking Expectations / management full-year outlook");
        var initial=match("initial outlook for (20\\d{2}) revenue to exceed \\$([0-9.]+) million",text);
        while(initial.find()) add(out,"revenue",initial.group(2),6,"USD",LocalDate.of(Integer.parseInt(initial.group(1)),1,1),LocalDate.of(Integer.parseInt(initial.group(1)),12,31),"GAAP","GUIDANCE","GREATER_THAN",initial.group(),"Forward-Looking Expectations / management initial outlook");
        return out;
    }
    private static void add(List<FinancialFact> out,String metric,String raw,int scale,String unit,LocalDate start,LocalDate end,String basis,String kind,String qualifier,String excerpt,String location) {
        out.add(new FinancialFact("f"+(out.size()+1),metric,new BigDecimal(raw).scaleByPowerOfTen(scale),unit,start,end,basis,"CONSOLIDATED",raw,location,kind,qualifier,excerpt));
    }
    private static Matcher match(String expression,String text){return Pattern.compile(expression,Pattern.CASE_INSENSITIVE).matcher(text);}
    private static int quarter(String value){return switch(value.toLowerCase(Locale.ROOT)){case "first"->1;case "second"->2;case "third"->3;default->4;};}
}
