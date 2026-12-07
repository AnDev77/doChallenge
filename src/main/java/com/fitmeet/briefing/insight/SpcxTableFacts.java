package com.fitmeet.briefing.insight;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.util.*;
import java.util.regex.Pattern;

/** Issuer-specific mapping of named financial/KPI rows, with explicit column periods and source units. */
final class SpcxTableFacts {
    private static final String MONTHS="January|February|March|April|May|June|July|August|September|October|November|December";
    private static final Pattern DATE=Pattern.compile("(?i)("+MONTHS+")\\s+(\\d{1,2})\\s*,?\\s*(20\\d{2})?");
    private static final Map<String,String> METRICS=Map.ofEntries(
        Map.entry("revenue","revenue"),Map.entry("total revenues","revenue"),
        Map.entry("income (loss) from operations","operating_income"),
        Map.entry("net income (loss)","net_income"),Map.entry("net income (loss) attributable to common stockholders","net_income"),
        Map.entry("net cash provided by operating activities","operating_cash_flow"),
        Map.entry("net cash provided by (used in) operating activities","operating_cash_flow"),
        Map.entry("purchases of property, plant and equipment","ppe_cash_outflow"),
        Map.entry("purchases of property, plant, and equipment","ppe_cash_outflow"),
        Map.entry("capital expenditures","capital_expenditure"),
        Map.entry("diluted","eps_diluted"),Map.entry("diluted net income (loss) per share","eps_diluted"),
        Map.entry("starlink consumer subscribers","consumer_service_lines"),Map.entry("starlink consumer arpu","monthly_consumer_arpu"));

    static List<FinancialFact> extract(org.jsoup.nodes.Document document) {
        var result=new ArrayList<FinancialFact>();
        var noteScales=noteTableScales(document);
        for(var table:FilingTable.read(document)) {
            // A hypothetical combined company is not reported consolidated GAAP performance.
            if(table.context().toLowerCase(Locale.ROOT).matches("(?s).*\\bpro[ -]forma\\b.*")) continue;
            String tableSegment="CONSOLIDATED";
            var contextParts=table.context().split(" / ");
            for(int p=contextParts.length-1;p>=0;p--) {
                if(contextParts[p].isBlank()) continue;
                if(Set.of("Space","Connectivity","SI").contains(contextParts[p].trim())) tableSegment=contextParts[p].trim().toUpperCase(Locale.ROOT);
                break; // A passing mention in an older paragraph cannot assign the table's scope.
            }
            String all=table.context()+" "+table.rows().stream().map(r->String.join(" ",r)).collect(java.util.stream.Collectors.joining(" "));
            boolean segments=all.contains("Connectivity")&&all.contains("Space")&&all.matches("(?s).*\\bSI\\b.*");
            var headers=new ArrayList<List<String>>();
            boolean started=false,sharesBlock=false;
            for(int r=0;r<table.rows().size();r++) {
                var row=table.rows().get(r);
                String label=row.stream().filter(s->!s.isBlank()).findFirst().orElse("").replaceAll("\\(\\d+\\)","").trim();
                String metric=METRICS.get(label.toLowerCase(Locale.ROOT)); String rowSegment=tableSegment;
                if(label.toLowerCase(Locale.ROOT).contains("weighted average shares")||label.toLowerCase(Locale.ROOT).contains("weighted-average common")) sharesBlock=true;
                if(label.equalsIgnoreCase("diluted")&&(sharesBlock||!all.toLowerCase(Locale.ROOT).contains("per share"))) metric=null;
                if(label.toLowerCase(Locale.ROOT).startsWith("purchases of property, plant, and equipment (related party of ")) metric="ppe_cash_outflow";
                if(segments&&Set.of("Space","Connectivity","SI").contains(label)) {metric="revenue";rowSegment=label.toUpperCase(Locale.ROOT);}
                if(metric!=null&&row.stream().noneMatch(s->s.replace("$","").replace(",","").trim().matches("\\(?-?[0-9]+(?:\\.[0-9]+)?\\)?"))) {headers.add(row);continue;}
                if(metric==null) {
                    // Column headers can reappear within one table (e.g. EPS). Numeric data rows are never headers.
                    String rowText=String.join(" ",row).toLowerCase(Locale.ROOT);
                    if(!started||rowText.contains("months ended")||rowText.contains("year ended")||rowText.contains("as of")) headers.add(row);
                    continue;
                }
                started=true;
                String headerText=headers.stream().map(h->String.join(" ",h)).collect(java.util.stream.Collectors.joining(" "));
                for(int c=0;c<row.size();c++) {
                    String literal=row.get(c).replace("$","").replace(",","").trim();
                    if(c>0&&row.get(c-1).equals("(")) literal="("+literal;
                    if(literal.startsWith("(")&&!literal.endsWith(")")&&c+1<row.size()&&row.get(c+1).equals(")")) literal+=")";
                    if(!literal.matches("\\(?-?[0-9]+(?:\\.[0-9]+)?\\)?")) continue;
                    var column=new StringBuilder();
                    for(var h:headers) if(c<h.size()) column.append(h.get(c)).append(' ');
                    String col=column.toString(); var date=period(col,headerText,table.context()); if(date==null) continue;
                    String segment=rowSegment;
                    if(segments&&rowSegment.equals("CONSOLIDATED")) {
                        if(col.contains("Connectivity")) segment="CONNECTIVITY";
                        else if(col.matches("(?s).*\\bSpace\\b.*")) segment="SPACE";
                        else if(col.matches("(?s).*\\bSI\\b.*")) segment="SI";
                    }
                    boolean operational=metric.equals("consumer_service_lines")||metric.equals("monthly_consumer_arpu");
                    String unit=metric.equals("consumer_service_lines")?"service_lines":metric.equals("monthly_consumer_arpu")?"USD_PER_MONTH":metric.equals("eps_diluted")?"USD_PER_SHARE":"USD";
                    String units=(table.context()+" "+headerText).toLowerCase(Locale.ROOT);
                    int scale=metric.equals("eps_diluted")||metric.equals("monthly_consumer_arpu")?0:units.contains("in millions")?6:units.contains("in thousands")?3:noteScales.getOrDefault(table.ordinal(),0);
                    if(scale==0&&!metric.equals("eps_diluted")&&!metric.equals("monthly_consumer_arpu")) continue; // Never infer missing scale.
                    var value=new BigDecimal(literal.replace("(","-").replace(")","")).scaleByPowerOfTen(scale);
                    LocalDate start=metric.equals("consumer_service_lines")?null:date.start();
                    if(metric.equals("consumer_service_lines")) segment="CONNECTIVITY";
                    if(metric.equals("monthly_consumer_arpu")) segment="CONNECTIVITY";
                    String rowText=String.join(" | ",row);
                    String excerpt=table.context().substring(0,Math.min(350,table.context().length()))+" | column headers: "+col.substring(0,Math.min(600,col.length()))
                        +" | row: "+rowText.substring(0,Math.min(800,rowText.length()))+" | selected cell: "+row.get(c)
                        +(noteScales.containsKey(table.ordinal())?" | financial-notes declaration: tables in "+(noteScales.get(table.ordinal())==6?"millions":"thousands"):"");
                    result.add(new FinancialFact("t"+result.size(),metric,value,unit,start,date.end(),operational?"OPERATIONAL":"GAAP",segment,row.get(c),
                        "table "+table.ordinal()+" / row "+(r+1)+" / column "+(c+1)+" / "+label,"ACTUAL","EXACT",excerpt.substring(0,Math.min(2000,excerpt.length()))));
                }
            }
        }
        return result;
    }
    /** The issuer explicitly declares a scale for all financial-note tables, not every later table. */
    private static Map<Integer,Integer> noteTableScales(org.jsoup.nodes.Document document) {
        var scales=new HashMap<Integer,Integer>();int scale=0,ordinal=0;
        for(var element:document.getAllElements()) {
            String own=element.ownText().replace('\u00a0',' ').replaceAll("\\s+"," ").trim().toLowerCase(Locale.ROOT);
            if(own.matches("\\(?tables in (millions|thousands), except per share data\\)?")) scale=own.contains("millions")?6:3;
            if(own.matches("item\\s*2\\..*")) scale=0; // End of financial statements/notes: MD&A declares its own units.
            if(element.normalName().equals("table")){ordinal++;if(scale!=0)scales.put(ordinal,scale);}
        }
        return scales;
    }
    private static Period period(String col,String header,String context) {
        var years=Pattern.compile("\\b20\\d{2}\\b").matcher(col); String year=null;
        while(years.find()) {if(year!=null&&!year.equals(years.group())) return null;year=years.group();}
        var d=DATE.matcher(col); String month=null,day=null;
        if(d.find()){month=d.group(1);day=d.group(2);if(year==null)year=d.group(3);}
        if(month==null){d=DATE.matcher(header);if(d.find()){month=d.group(1);day=d.group(2);} }
        if(month==null||year==null) return null;
        LocalDate end=LocalDate.of(Integer.parseInt(year),Month.valueOf(month.toUpperCase(Locale.ROOT)),Integer.parseInt(day));
        String duration=col.toLowerCase(Locale.ROOT);
        if(duration.contains("as of")||header.toLowerCase(Locale.ROOT).contains("as of")&&!duration.contains("months")) return new Period(null,end);
        int months=duration.contains("three month")?3:duration.contains("nine month")?9:duration.contains("six month")?6:duration.contains("year ended")?12:0;
        if(months==0){String global=header.toLowerCase(Locale.ROOT);if(global.contains("three month")&&!global.contains("nine month"))months=3;else if(global.contains("nine month")&&!global.contains("three month"))months=9;}
        return months==0?null:new Period(end.withDayOfMonth(1).minusMonths(months-1),end);
    }
    private record Period(LocalDate start,LocalDate end) {}
}
