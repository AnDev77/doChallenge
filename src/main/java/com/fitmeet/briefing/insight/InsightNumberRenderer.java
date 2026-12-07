package com.fitmeet.briefing.insight;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.*;
import java.util.regex.Pattern;

/** Binds visible prose numbers to source facts; computes comparisons without asking the model to do arithmetic. */
final class InsightNumberRenderer {
    private static final Pattern TOKEN = Pattern.compile("\\{\\{([^{}]+)}}");
    private final Map<String, Expression> expressions = new LinkedHashMap<>();

    InsightNumberRenderer(List<FinancialFact> facts) {
        for (var fact : facts) {
            add("value:" + fact.id(), List.of(fact.id()), "SOURCE_VALUE", fact.value().toPlainString(), display(fact));
            add("period:" + fact.id(), List.of(fact.id()), "SOURCE_PERIOD", null, period(fact));
        }
        for (var current : facts) for (var previous : facts) {
            if (!comparable(current, previous)) continue;
            if (current.unit().equals("percent")) {
                var delta = current.value().subtract(previous.value());
                add("pp:" + current.id() + ":" + previous.id(), List.of(current.id(), previous.id()),
                    "PERCENTAGE_POINT_DIFFERENCE", delta.toPlainString(), decimal(delta) + "%p");
            } else if (previous.value().signum() > 0 && current.value().signum() >= 0) {
                var change = current.value().subtract(previous.value()).multiply(new BigDecimal("100"))
                    .divide(previous.value(), 1, RoundingMode.HALF_UP);
                add("yoy:" + current.id() + ":" + previous.id(), List.of(current.id(), previous.id()),
                    "(current-previous)/previous*100; HALF_UP 1 decimal", change.toPlainString(), change.toPlainString() + "%");
            } else if (previous.value().signum()<0&&current.value().signum()>0) {
                add("transition:"+current.id()+":"+previous.id(),List.of(current.id(),previous.id()),"LOSS_TO_PROFIT",null,"흑자 전환");
            } else if(previous.value().signum()>0&&current.value().signum()<0) {
                add("transition:"+current.id()+":"+previous.id(),List.of(current.id(),previous.id()),"PROFIT_TO_LOSS",null,"적자 전환");
            }
        }
    }

    InsightNumberRenderer(List<FinancialFact> facts,String sourceForm) {
        this(facts);
        if(sourceForm!=null&&Set.of("6-K","8-K","10-Q","10-K").contains(sourceForm))
            add("source-form",List.of(),"SOURCE_FORM",null,sourceForm);
    }

    ArrayNode catalog(ObjectMapper mapper) {
        var array = mapper.createArrayNode();
        expressions.forEach((key, item) -> {
            var node = array.addObject().put("token", "{{" + key + "}}").put("display", item.display())
                .put("operation", item.operation());
            if (item.value() != null) node.put("value", item.value());
            var refs = node.putArray("factIds");
            item.factIds().forEach(refs::add);
        });
        return array;
    }

    String render(String text, Set<String> factIds) {
        var available = expressions.entrySet().stream().filter(e -> factIds.containsAll(e.getValue().factIds())).toList();
        var matcher = TOKEN.matcher(text);
        var rendered = new StringBuilder();
        while (matcher.find()) {
            var expression = expressions.get(matcher.group(1));
            if (expression == null || !factIds.containsAll(expression.factIds()))
                throw new IllegalStateException("Number expression lacks referenced source facts");
            matcher.appendReplacement(rendered, java.util.regex.Matcher.quoteReplacement(expression.display()));
        }
        matcher.appendTail(rendered);
        String result = rendered.toString();
        if (result.contains("{{") || result.contains("}}")) throw new IllegalStateException("Invalid number expression");

        // Literal numbers are also accepted when they copy an exact catalog expression for these facts.
        // Mask whole expressions, rather than accepting a matching digit substring with a different unit/sign.
        var masked = new StringBuilder(result);
        for (var item : available.stream().map(Map.Entry::getValue)
                .sorted(Comparator.comparingInt((Expression e) -> e.display().length()).reversed()).toList()) {
            var matches = Pattern.compile("(?<![\\p{N}+−-])(?<!\\p{N}[.,])" + Pattern.quote(item.display())
                + "(?![\\p{N}%pP]|[.,]\\p{N})").matcher(result);
            while (matches.find()) for (int i = matches.start(); i < matches.end(); i++) masked.setCharAt(i, ' ');
        }
        if (masked.codePoints().anyMatch(Character::isDigit))
            throw new UnverifiedInsightNumberException(masked.toString());
        return result;
    }

    /** Canonical tokens already identify exact verified source facts; link them without guessing prose. */
    Set<String> referencedFacts(String text) {
        var refs=new LinkedHashSet<String>(); var matcher=TOKEN.matcher(text);
        while(matcher.find()) {
            var expression=expressions.get(matcher.group(1));
            if(expression==null) throw new IllegalStateException("Number expression lacks referenced source facts");
            refs.addAll(expression.factIds());
        }
        return Set.copyOf(refs);
    }

    private void add(String key, List<String> refs, String operation, String value, String display) {
        expressions.put(key, new Expression(refs, operation, value, display));
    }

    /** Fixed grammatical equivalents only, after value/period/qualifier validation. No numeric rewriting. */
    static String normalizeKoreanProse(String text) {
        return text.replace("달러 초과을 초과","달러를 초과").replace("달러 초과를 초과","달러를 초과")
            .replace("달러/주으로","달러/주로").replace("달러/주을","달러/주를")
            .replace("달러으로","달러로").replace("달러을","달러를")
            .replaceAll("연간(?:\\s+연간)+","연간").replaceAll("약(?:\\s+약)+(?=\\s)","약")
            .replaceAll("누적(?:\\s+누적)+","누적").replaceAll("기준(?:\\s+기준)+","기준");
    }

    private static boolean comparable(FinancialFact current, FinancialFact previous) {
        return current.kind().equals("ACTUAL") && previous.kind().equals("ACTUAL")
            && current.metric().equals(previous.metric()) && current.unit().equals(previous.unit())
            && Objects.equals(current.basis(), previous.basis()) && Objects.equals(current.segment(), previous.segment())
            && (current.start() == null && previous.start() == null || current.start() != null && previous.start() != null
            && current.start().minusYears(1).equals(previous.start())) && current.end().minusYears(1).equals(previous.end());
    }

    static String display(FinancialFact fact) {
        String prefix=fact.qualifier().equals("APPROXIMATE")?"약 ":"";
        String suffix=fact.qualifier().equals("GREATER_THAN")?" 초과":"";
        return prefix+quantity(fact)+suffix;
    }
    private static String quantity(FinancialFact fact) {
        if (fact.unit().equals("percent")) return decimal(fact.value()) + "%";
        if (fact.unit().equals("USD_PER_SHARE")) return decimal(fact.value()) + " 달러/주";
        if (fact.unit().equals("USD_PER_MONTH")) return "월 " + decimal(fact.value()) + " 달러";
        if (fact.unit().equals("service_lines")) return decimal(fact.value()) + " 회선";
        if (!fact.unit().equals("USD")) throw new IllegalStateException("Unsupported prose number unit");
        var amount = fact.value();
        // Korean large-number units, without rounding away source precision.
        if (amount.stripTrailingZeros().scale() <= 0 && amount.abs().compareTo(new BigDecimal("10000")) >= 0) {
            var integer = amount.abs().toBigIntegerExact();
            var hundredMillion = integer.divideAndRemainder(java.math.BigInteger.valueOf(100000000));
            var tenThousand = hundredMillion[1].divideAndRemainder(java.math.BigInteger.valueOf(10000));
            var parts = new ArrayList<String>();
            if (hundredMillion[0].signum() > 0) parts.add(decimal(new BigDecimal(hundredMillion[0])) + "억");
            if (tenThousand[0].signum() > 0) parts.add(decimal(new BigDecimal(tenThousand[0])) + "만");
            if (tenThousand[1].signum() > 0) parts.add(decimal(new BigDecimal(tenThousand[1])));
            return (amount.signum() < 0 ? "-" : "") + String.join(" ", parts) + " 달러";
        }
        return decimal(amount) + " 달러";
    }

    private static String decimal(BigDecimal value) {
        var format = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));
        format.setMaximumFractionDigits(Math.max(0, value.scale()));
        format.setRoundingMode(RoundingMode.UNNECESSARY);
        return format.format(value);
    }

    static String period(FinancialFact fact) {
        var start = fact.start(); var end = fact.end();
        if (start == null) return end + " 기준";
        if(start.getMonthValue()==1&&start.getDayOfMonth()==1&&end.getMonthValue()==12&&end.getDayOfMonth()==31&&start.getYear()==end.getYear()) return start.getYear()+"년 연간";
        if(start.getMonthValue()==1&&start.getDayOfMonth()==1&&end.getMonthValue()>3&&start.getYear()==end.getYear()) return start.getYear()+"년 1~"+end.getMonthValue()+"월 누적";
        if (start.getDayOfMonth() == 1 && (start.getMonthValue() - 1) % 3 == 0
                && start.plusMonths(3).minusDays(1).equals(end))
            return start.getYear() + "년 " + ((start.getMonthValue() - 1) / 3 + 1) + "분기";
        return start + " ~ " + end;
    }

    private record Expression(List<String> factIds, String operation, String value, String display) {}
}
