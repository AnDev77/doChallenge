package com.fitmeet.briefing.insight;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;

/** Recognized event-only 8-Ks are retained as sources, but are not quarterly earnings reports. */
final class NonResultsCurrentReport {
    private static final Pattern ITEM=Pattern.compile("(?i)\\bItem\\s+(\\d\\.\\d{2})\\b");
    private static final Pattern RESULTS=Pattern.compile("(?i)\\b(?:revenues?|earnings|profits?|margins?|net income|operating income|cash flows?|financial results|quarterly results|(?:three|six|nine) months ended)\\b");
    private static final Set<String> EVENT_ITEMS=Set.of("1.01","1.02","2.03","3.02","5.02","5.03","5.07","8.01");

    static boolean recognized(byte[] raw,String expectedCik) {
        var document=Jsoup.parse(new String(raw,StandardCharsets.UTF_8));
        String text=document.text();
        if(!Pattern.compile("(?i)\\bFORM\\s*8-K\\b").matcher(text).find()
                ||!Pattern.compile("(?i)\\bCURRENT REPORT\\b").matcher(text).find()||RESULTS.matcher(text).find()) return false;
        var items=new HashSet<String>();var matcher=ITEM.matcher(text);
        while(matcher.find()) items.add(matcher.group(1));
        items.remove("9.01"); // Exhibits alone do not establish a non-results purpose.
        if(items.isEmpty()||!EVENT_ITEMS.containsAll(items)) return false;
        // Other Events is broad: only the observed equipment/finance lease purpose is recognized here.
        if(items.contains("8.01")&&!Pattern.compile("(?i)\\b(?:equipment|finance)\\s+lease\\b").matcher(text).find()) return false;
        for(var element:document.getAllElements()) {
            String name=element.normalName();
            if((name.equals("xbrli:identifier")||name.equals("identifier"))
                    &&!element.text().trim().replaceFirst("^0+","").equals(expectedCik.replaceFirst("^0+","")))
                throw new IllegalArgumentException("iXBRL issuer mismatch in current report");
        }
        return true;
    }
}
