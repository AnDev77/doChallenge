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
    private final Map<String,Number> values=new LinkedHashMap<>();
    public DailyNumberCatalog(MarketMetrics.Result market,List<DailyEvidenceSource.Item> evidence){
        addMarket("close","종가",market.close(),"USD","m-current");addMarket("previousClose","직전 거래일 종가",market.previousClose(),"USD","m-previous");
        addMarket("returnPct","등락률",market.returnPct(),"PERCENT","m-calculation");addMarket("volumeRatio20d","거래량 배수",market.volumeRatio20d(),"RATIO","m-calculation");
        for(var item:evidence){var matcher=SOURCE.matcher(item.text());int ordinal=0;
            while(matcher.find()){
                if(values.size()>1000)throw new IllegalStateException("Daily source number budget exceeded");
                String span=matcher.group(),id="source-"+item.id()+"-"+(ordinal++);
                String numeric=span.replaceAll("[^0-9.,+\\-]","").replace(",","");
                try {var value=new BigDecimal(numeric);String lower=span.toLowerCase(Locale.ROOT);
                    BigDecimal magnitude=lower.endsWith("trillion")?new BigDecimal("1000000000000"):lower.endsWith("billion")?new BigDecimal("1000000000"):lower.endsWith("million")?new BigDecimal("1000000"):lower.endsWith("thousand")?new BigDecimal("1000"):BigDecimal.ONE;
                    String unit=span.startsWith("$")?"USD":span.startsWith("€")?"EUR":span.startsWith("£")?"GBP":span.endsWith("%")||lower.endsWith("percent")?"PERCENT":lower.endsWith("bps")?"BASIS_POINTS":"SOURCE_LITERAL";
                    values.put(id,new Number(id,"SOURCE_NUMBER",value.multiply(magnitude).toPlainString(),unit,"1",span,item.id(),span));
                }catch(NumberFormatException error){throw new IllegalStateException("Source number cannot be represented");}
            }
        }
    }
    private void addMarket(String id,String label,BigDecimal value,String unit,String evidence){
        if(value==null)return;
        String display=value.setScale(2,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()+switch(unit){case "USD"->"달러";case "PERCENT"->"%";default->"배";};
        values.put(id,new Number(id,"MARKET_FACT",value.toPlainString(),unit,"1",display,evidence,label));
    }
    public ArrayNode json(){var result=NewsCaptureMain.JSON.createArrayNode();for(var number:values.values())result.add(NewsCaptureMain.JSON.valueToTree(number));return result;}
    public String render(String text,Set<String> declaredFacts,Set<String> declaredEvidence){
        if(text==null||text.isBlank()||text.length()>1600)throw new IllegalStateException("Invalid daily claim text");
        var matcher=TOKEN.matcher(text);var buffer=new StringBuffer();var used=new HashSet<String>();
        while(matcher.find()){
            var number=values.get(matcher.group(1));if(number==null||!declaredFacts.contains(number.id())||!declaredEvidence.contains(number.evidenceId()))
                throw new IllegalStateException("Daily numeric fact/evidence reference missing");
            used.add(number.id());matcher.appendReplacement(buffer,Matcher.quoteReplacement(number.display()));
        }
        matcher.appendTail(buffer);
        if(TOKEN.matcher(text).replaceAll("").matches("(?s).*[0-9].*")||TOKEN.matcher(text).replaceAll("").contains("{{"))
            throw new IllegalStateException("Daily numeric expression lacks a source fact");
        if(!used.equals(declaredFacts))throw new IllegalStateException("Unused daily numeric fact reference");
        return buffer.toString();
    }
}
