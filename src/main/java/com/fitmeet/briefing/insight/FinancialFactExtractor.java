package com.fitmeet.briefing.insight;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Conservative source adapters. Unsupported/ambiguous facts are never guessed. */
public final class FinancialFactExtractor {
    // Absence is skippable only when the source has no recognizable financial content.
    // Unsupported financial presentations remain errors rather than selecting an older report.
    private static final Pattern FINANCIAL_CONTENT = Pattern.compile(
        "(?i)\\b(revenues?|sales|earnings|financial (?:results|statements)|profits?|losses?|margins?"
        + "|(?:operating|net) income|cash flows?|capital expenditures?|EPS|EBITDA|ARPU)\\b|\\p{Sc}\\s*[0-9]");
    private static final Map<String, String> METRICS = Map.ofEntries(
        Map.entry("revenuefromcontractwithcustomerexcludingassessedtax", "revenue"),
        Map.entry("revenues", "revenue"), Map.entry("salesrevenuenet", "revenue"),
        Map.entry("grossprofit", "gross_profit"), Map.entry("operatingincomeloss", "operating_income"),
        Map.entry("netincomeloss", "net_income"), Map.entry("earningspersharediluted", "eps_diluted"),
        Map.entry("netcashprovidedbyusedinoperatingactivities", "operating_cash_flow"),
        Map.entry("paymentstoacquirepropertyplantandequipment", "ppe_cash_outflow"));

    public List<FinancialFact> extract(byte[] raw, String symbol, String cik) {
        var doc = Jsoup.parse(new String(raw, StandardCharsets.UTF_8));
        if (symbol.equals("CAMT")) {
            var visible=doc.clone();visible.select("[hidden], [aria-hidden=true], script, style").remove();
            for(var el:visible.select("[style]")) if(el.attr("style").toLowerCase(Locale.ROOT).replaceAll("\\s+","").matches(".*(?:display:none|visibility:hidden).*")) el.remove();
            var camt = CamtFinancialFacts.extract(visible.text());
            if (!camt.isEmpty()) return List.copyOf(camt);
        }
        var facts = new ArrayList<FinancialFact>();
        var keys = new LinkedHashMap<String, FinancialFact>();
        for (Element el : doc.getAllElements()) {
            if (!el.normalName().equals("ix:nonfraction")) continue;
            String concept = el.attr("name").toLowerCase(Locale.ROOT);
            String metric = concept.startsWith("us-gaap:") ? METRICS.get(concept.substring(8)) : null;
            if (metric == null || el.parents().stream().anyMatch(p -> p.normalName().equals("ix:hidden"))) continue;
            Element context = doc.getElementById(el.attr("contextref"));
            Element unit = doc.getElementById(el.attr("unitref"));
            if (context == null || unit == null) continue;
            // Segment/dimension semantics need a separate mapping; do not label them consolidated.
            if (context.getAllElements().stream().anyMatch(e -> e.normalName().endsWith(":explicitmember")
                    || e.normalName().endsWith(":typedmember") || e.normalName().endsWith(":segment"))) continue;
            String entity = text(context, "identifier");
            if (entity.isBlank() || !entity.replaceFirst("^0+", "").equals(cik.replaceFirst("^0+", "")))
                throw new IllegalArgumentException("iXBRL issuer mismatch");
            String startText = text(context, "startdate");
            String endText = text(context, "enddate");
            if (endText.isBlank()) endText = text(context, "instant");
            if (endText.isBlank()) continue;
            String measure = text(unit, "measure").toLowerCase(Locale.ROOT);
            boolean perShare = metric.equals("eps_diluted") && unit.getAllElements().stream().anyMatch(e -> e.normalName().endsWith("divide"))
                && unit.getAllElements().stream().filter(e -> e.normalName().endsWith("measure")).map(Element::text).toList().equals(List.of("iso4217:USD","xbrli:shares"));
            if (!measure.equals("iso4217:usd") || unit.getAllElements().stream().anyMatch(e -> e.normalName().endsWith("divide")) && !perShare) continue;
            if (metric.equals("eps_diluted") && !perShare) continue;
            String literal = el.text().trim();
            String format = el.attr("format").toLowerCase(Locale.ROOT);
            if (!format.isBlank() && !format.endsWith(":num-dot-decimal")) continue;
            if (literal.length() > 60 || !literal.matches("(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:\\.[0-9]+)?")) continue;
            if (!el.attr("sign").isBlank() && !el.attr("sign").equals("-")) continue;
            int scale = el.hasAttr("scale") ? Integer.parseInt(el.attr("scale")) : 0;
            if (Math.abs(scale) > 12) throw new IllegalArgumentException("Unsupported iXBRL scale");
            BigDecimal value = new BigDecimal(literal.replace(",", "")).scaleByPowerOfTen(scale);
            if (el.attr("sign").equals("-")) value = value.negate();
            if(metric.equals("ppe_cash_outflow")) value=value.abs().negate(); // Payment magnitude -> cash-flow outflow.
            var start = startText.isBlank() ? null : LocalDate.parse(startText);
            var end = LocalDate.parse(endText);
            String key = metric + ":" + start + ":" + end;
            var fact = new FinancialFact("f" + (keys.size() + 1), metric, value, perShare ? "USD_PER_SHARE" : "USD", start, end,
                "GAAP", "CONSOLIDATED", literal, "iXBRL " + el.attr("name") + " / context " + context.id(), "ACTUAL","EXACT",
                el.parent().text().substring(0,Math.min(2000,el.parent().text().length())));
            if (keys.containsKey(key) && keys.get(key).value().compareTo(value) != 0)
                throw new IllegalArgumentException("Conflicting source facts");
            keys.putIfAbsent(key, fact);
            if (keys.size() > 100) throw new IllegalArgumentException("Too many financial facts");
        }
        facts.addAll(keys.values());
        if (symbol.equals("SPCX")) {
            for (var item : SpcxTableFacts.extract(doc)) {
                var same = facts.stream().filter(f -> f.metric().equals(item.metric()) && f.unit().equals(item.unit())
                    && java.util.Objects.equals(f.start(),item.start()) && f.end().equals(item.end())
                    && f.basis().equals(item.basis()) && f.segment().equals(item.segment())).findFirst();
                if (same.isPresent()) {
                    if (same.get().value().compareTo(item.value())!=0) throw new IllegalArgumentException("Conflicting source facts: "+item.metric()+" / "+item.segment()+" / "+item.start()+".."+item.end()+" / "+same.get().value()+" != "+item.value()+" / "+item.location());
                } else facts.add(new FinancialFact("f"+(facts.size()+1),item.metric(),item.value(),item.unit(),item.start(),item.end(),item.basis(),item.segment(),item.rawValue(),item.location(),item.kind(),item.qualifier(),item.excerpt()));
            }
        }
        if (facts.isEmpty()) {
            boolean tagged = doc.getAllElements().stream().anyMatch(e -> e.normalName().equals("ix:nonfraction"));
            if (tagged || FINANCIAL_CONTENT.matcher(doc.text()).find())
                throw new IllegalStateException("No supported, unambiguous financial facts");
            throw new NoFinancialDataException();
        }
        return List.copyOf(facts);
    }

    /** A verified non-financial source, distinct from unsupported or corrupt financial content. */
    static final class NoFinancialDataException extends IllegalStateException {
        NoFinancialDataException() { super("No supported, unambiguous financial facts: non-financial source"); }
    }

    private static String text(Element root, String local) {
        return root.getAllElements().stream().filter(e -> e.normalName().equals(local)
            || e.normalName().endsWith(":" + local)).findFirst().map(Element::text).orElse("");
    }

    // CAMT's untagged release expresses revenue in a full sentence, including the period and scale.
    private static void extractCamt(String text, List<FinancialFact> facts) {
        var revenue = Pattern.compile("(?i)Revenues for the (first|second|third|fourth) quarter of (20\\d{2}) were \\$([0-9]+(?:\\.[0-9]+)?) million\\.").matcher(text);
        if (!revenue.find()) return;
        int year = Integer.parseInt(revenue.group(2));
        int quarter = switch (revenue.group(1).toLowerCase(Locale.ROOT)) { case "first" -> 1; case "second" -> 2; case "third" -> 3; default -> 4; };
        LocalDate start = LocalDate.of(year, quarter * 3 - 2, 1), end = start.plusMonths(3).minusDays(1);
        facts.add(new FinancialFact("f1", "revenue", new BigDecimal(revenue.group(3)).movePointRight(6),
            "USD", start, end, "GAAP", "CONSOLIDATED", revenue.group(3), "Third Quarter Financial Results / revenue sentence"));
        String remainder = text.substring(revenue.end());
        var prior = Pattern.compile("(?i)^ This compares to (first|second|third|fourth) quarter (20\\d{2}) revenues of \\$([0-9]+(?:\\.[0-9]+)?) million").matcher(remainder);
        if (prior.find() && prior.group(1).equalsIgnoreCase(revenue.group(1)) && Integer.parseInt(prior.group(2)) == year - 1)
            facts.add(new FinancialFact("f2", "revenue", new BigDecimal(prior.group(3)).movePointRight(6),
                "USD", start.minusYears(1), end.minusYears(1), "GAAP", "CONSOLIDATED", prior.group(3), "Financial Results / comparative revenue sentence"));
        var margins = Pattern.compile("(?i)Gross profit on a (GAAP|non-GAAP) basis in the quarter totaled \\$[0-9.]+ million \\(([0-9.]+)% of revenues\\)[^.]{0,250}compared to \\$[0-9.]+ million \\(([0-9.]+)% of revenues\\) in the (first|second|third|fourth) quarter of (20\\d{2})").matcher(remainder);
        while (margins.find()) {
            if (!margins.group(4).equalsIgnoreCase(revenue.group(1)) || Integer.parseInt(margins.group(5)) != year - 1) continue;
            String basis = margins.group(1).equalsIgnoreCase("GAAP") ? "GAAP" : "NON_GAAP";
            for (int offset = 0; offset < 2; offset++) {
                String literal = margins.group(2 + offset);
                BigDecimal value = new BigDecimal(literal);
                if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(new BigDecimal("100")) > 0) throw new IllegalArgumentException("Invalid margin");
                facts.add(new FinancialFact("f"+(facts.size()+1), "gross_margin", value, "percent",
                    start.minusYears(offset), end.minusYears(offset), basis, "CONSOLIDATED", literal, "Financial Results / " + basis + " gross margin sentence"));
            }
        }
        var operating = Pattern.compile("(?i)Operating income on a (GAAP|non-GAAP) basis in the quarter totaled \\$([0-9.]+) million \\([0-9.]+% of revenues\\)[^.]{0,250}compared to \\$([0-9.]+) million \\([0-9.]+% of revenues\\) in the (first|second|third|fourth) quarter of (20\\d{2})").matcher(remainder);
        while (operating.find()) {
            if (!operating.group(4).equalsIgnoreCase(revenue.group(1)) || Integer.parseInt(operating.group(5)) != year - 1) continue;
            for (int offset = 0; offset < 2; offset++) {
                String literal = operating.group(2+offset);
                facts.add(new FinancialFact("f"+(facts.size()+1), "operating_income", new BigDecimal(literal).movePointRight(6), "USD",
                    start.minusYears(offset),end.minusYears(offset),operating.group(1).equalsIgnoreCase("GAAP") ? "GAAP" : "NON_GAAP",
                    "CONSOLIDATED",literal,"Financial Results / operating income sentence"));
            }
        }
        var cash = Pattern.compile("(?i)During the (first|second|third|fourth) quarter, the Company generated an operating cash flow of \\$([0-9.]+) million\\.").matcher(remainder);
        if (cash.find() && cash.group(1).equalsIgnoreCase(revenue.group(1)))
            facts.add(new FinancialFact("f"+(facts.size()+1),"operating_cash_flow",new BigDecimal(cash.group(2)).movePointRight(6),"USD",
                start,end,"GAAP","CONSOLIDATED",cash.group(2),"Financial Results / quarterly operating cash flow sentence"));
    }
}
