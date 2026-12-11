package com.fitmeet.daily;

import com.fasterxml.jackson.databind.node.*;
import java.math.*;
import java.util.*;
import java.util.regex.*;

/** Market calculations are typed facts. Source number spans preserve exact source wording and context. */
public final class DailyNumberCatalog {
    public record Number(String id,String kind,String value,String unit,String scale,String display,String evidenceId,String sourceSpan) {}
    private static final Pattern SOURCE=Pattern.compile("(?<![A-Za-z0-9])[$€£]?[+-]?[0-9]+(?:,[0-9]{3})*(?:\\.[0-9]+)?(?:\\s*(?:trillion|billion|million|thousand|percent|bps|%))?",Pattern.CASE_INSENSITIVE);
    private static final Pattern TOKEN=Pattern.compile("\\{\\{([a-zA-Z0-9_.-]+)}}");
    private static final List<String> MONTHS=List.of("January","February","March","April","May","June","July","August","September","October","November","December");
    private static final Pattern MONTH=Pattern.compile("\\b("+String.join("|",MONTHS)+")(?=\\s+(?:[0-9]{1,2}(?:,|\\s|$)|[0-9]{4}\\b)|[-\\s]+quarter\\b)");
    private static final List<String> CARDINALS=List.of("zero","one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen","twenty");
    private static final Pattern CARDINAL=Pattern.compile("\\b("+String.join("|",CARDINALS)+")(?=\\s+(?:buildings?|gigawatts?|megawatts?|jobs?|positions?|days?|months?|years?)\\b)",Pattern.CASE_INSENSITIVE);
    private final Map<String,Number> values=new LinkedHashMap<>();
    public DailyNumberCatalog(MarketMetrics.Result market,List<DailyEvidenceSource.Item> evidence){
        addMarket("close","종가",market.close(),"USD","m-current");addMarket("previousClose","직전 거래일 종가",market.previousClose(),"USD","m-previous");
        addMarket("returnPct","등락률",market.returnPct(),"PERCENT","m-calculation");addMarket("volumeRatio20d","거래량 배수",market.volumeRatio20d(),"RATIO","m-calculation");
        if(market.volumeRatio20d()!=null)addMarket("volumeWindowSessions","거래량 비교의 이전 완료 거래일 수",new BigDecimal("20"),"SESSIONS","m-calculation");
        for(var item:evidence){var matcher=SOURCE.matcher(item.text());int ordinal=0;
            while(matcher.find()){
                if(values.size()>1000)throw new IllegalStateException("Daily source number budget exceeded");
                String span=matcher.group(),id="source-"+item.id()+"-"+(ordinal++);
                String numeric=span.replaceAll("[^0-9.,+\\-]","").replace(",","");
                try {var value=new BigDecimal(numeric);String lower=span.toLowerCase(Locale.ROOT);
                    BigDecimal magnitude=lower.endsWith("trillion")?new BigDecimal("1000000000000"):lower.endsWith("billion")?new BigDecimal("1000000000"):lower.endsWith("million")?new BigDecimal("1000000"):lower.endsWith("thousand")?new BigDecimal("1000"):BigDecimal.ONE;
                    String unit=span.startsWith("$")?"USD":span.startsWith("€")?"EUR":span.startsWith("£")?"GBP":span.endsWith("%")||lower.endsWith("percent")?"PERCENT":lower.endsWith("bps")?"BASIS_POINTS":"SOURCE_LITERAL";
                    var base=value.multiply(magnitude);
                    values.put(id,new Number(id,"SOURCE_NUMBER",base.toPlainString(),unit,"1",moneyDisplay(base,unit,span),item.id(),span));
                }catch(NumberFormatException error){throw new IllegalStateException("Source number cannot be represented");}
            }
            var months=MONTH.matcher(item.text());int monthOrdinal=0;
            while(months.find()){
                if(values.size()>=1000)throw new IllegalStateException("Daily source number budget exceeded");
                String span=months.group(1),value=Integer.toString(MONTHS.indexOf(span)+1),id="source-"+item.id()+"-month-"+(monthOrdinal++);
                values.put(id,new Number(id,"SOURCE_NUMBER",value,"MONTH","1",value+"월",item.id(),span));
            }
            var cardinals=CARDINAL.matcher(item.text());int cardinalOrdinal=0;
            while(cardinals.find()){
                String prefix=item.text().substring(Math.max(0,cardinals.start()-40),cardinals.start()).toLowerCase(Locale.ROOT);
                if(prefix.matches("(?s).*\\b(?:"+String.join("|",CARDINALS)+"|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred|thousand|million)[ -]+$"))continue;
                if(values.size()>=1000)throw new IllegalStateException("Daily source number budget exceeded");
                String span=cardinals.group(1),value=Integer.toString(CARDINALS.indexOf(span.toLowerCase(Locale.ROOT))),id="source-"+item.id()+"-cardinal-"+(cardinalOrdinal++);
                values.put(id,new Number(id,"SOURCE_NUMBER",value,"SOURCE_LITERAL","1",value,item.id(),span));
            }
        }
    }
    private static String moneyDisplay(BigDecimal value,String unit,String fallback){
        String currency=switch(unit){case "USD"->"달러";case "EUR"->"유로";case "GBP"->"파운드";default->null;};
        if(currency==null)return fallback;
        var abs=value.abs();BigDecimal divisor;String scale;
        if(abs.compareTo(new BigDecimal("1000000000000"))>=0){divisor=new BigDecimal("1000000000000");scale="조";}
        else if(abs.compareTo(new BigDecimal("100000000"))>=0){divisor=new BigDecimal("100000000");scale="억";}
        else if(abs.compareTo(new BigDecimal("10000"))>=0){divisor=new BigDecimal("10000");scale="만";}
        else{divisor=BigDecimal.ONE;scale="";}
        return value.divide(divisor).stripTrailingZeros().toPlainString()+scale+" "+currency;
    }
    private void addMarket(String id,String label,BigDecimal value,String unit,String evidence){
        if(value==null)return;
        String display=value.setScale(2,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()+switch(unit){case "USD"->"달러";case "PERCENT"->"%";case "SESSIONS"->"";default->"배";};
        values.put(id,new Number(id,"MARKET_FACT",value.toPlainString(),unit,"1",display,evidence,label));
    }
    public ArrayNode json(){var result=NewsCaptureMain.JSON.createArrayNode();for(var number:values.values())result.add(NewsCaptureMain.JSON.valueToTree(number));return result;}
    private String tokenId(String expression){
        if(values.containsKey(expression))return expression;
        if(expression.startsWith("numberCatalog.")&&expression.endsWith(".display"))return expression.substring("numberCatalog.".length(),expression.length()-".display".length());
        return expression;
    }
    /** Resolve intrinsic server fact provenance, never infer a news citation from model prose. */
    public Set<String> marketEvidence(String text,Set<String> declaredFacts){
        var result=new LinkedHashSet<String>();if(text==null)return result;
        var tokens=TOKEN.matcher(text);while(tokens.find()){
            var number=values.get(tokenId(tokens.group(1)));
            if(number!=null&&number.kind().equals("MARKET_FACT")&&declaredFacts.contains(number.id()))result.add(number.evidenceId());
        }return result;
    }
    public void requireQuotedNumbers(Set<String> facts,com.fasterxml.jackson.databind.JsonNode quotes){
        for(String fact:facts){var number=values.get(fact);
            if(number==null||!number.kind().equals("SOURCE_NUMBER"))continue;
            // Exact quote validity is checked separately against the same source. A title's
            // "$50 Billion" and its body's "$50 billion" express the same numeric span.
            boolean found=false;for(var quote:quotes)if(quote.path("evidenceId").asText().equals(number.evidenceId())&&quote.path("text").asText().toLowerCase(Locale.ROOT).contains(number.sourceSpan().toLowerCase(Locale.ROOT)))found=true;
            if(!found)throw new IllegalStateException("Numeric source fact missing from cited quote");
        }
    }
    public String render(String text,Set<String> declaredFacts,Set<String> declaredEvidence){
        if(text==null||text.isBlank()||text.length()>1600)throw new IllegalStateException("Invalid daily claim text");
        var matcher=TOKEN.matcher(text);var buffer=new StringBuffer();var used=new HashSet<String>();
        while(matcher.find()){
            var number=values.get(tokenId(matcher.group(1)));if(number==null||!declaredFacts.contains(number.id())||!declaredEvidence.contains(number.evidenceId()))
                throw new IllegalStateException("Daily numeric fact/evidence reference missing");
            String display=number.display();
            String suffix=switch(number.unit()){case "MONTH"->"월";case "USD"->"달러";case "EUR"->"유로";case "GBP"->"파운드";case "PERCENT"->"%";case "RATIO"->"배";default->"";};
            if(!suffix.isEmpty()&&display.endsWith(suffix)&&text.startsWith(suffix,matcher.end()))display=display.substring(0,display.length()-suffix.length());
            used.add(number.id());matcher.appendReplacement(buffer,Matcher.quoteReplacement(display));
        }
        matcher.appendTail(buffer);
        if(TOKEN.matcher(text).replaceAll("").matches("(?s).*[0-9].*")||TOKEN.matcher(text).replaceAll("").contains("{{"))
            throw new IllegalStateException("Daily numeric expression lacks a source fact");
        if(!used.equals(declaredFacts))throw new IllegalStateException("Unused daily numeric fact reference");
        return buffer.toString();
    }
}
