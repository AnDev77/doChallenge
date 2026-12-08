package com.fitmeet.daily;

import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.jsoup.Jsoup;

/** Provider data only; source prose never becomes system instructions. */
public record NewsArticle(String provider,String sourceId,String publisher,URI canonicalUrl,String headline,
        String summary,String body,Set<String> symbols,Instant publishedAt,Instant updatedAt,Instant fetchedAt,
        String rawSha256,String contentSha256) {
    public NewsArticle {
        if(symbols==null)throw new IllegalArgumentException("Invalid news symbols");
        symbols=Set.copyOf(symbols);
        if(!"alpaca".equals(provider)||sourceId==null||!sourceId.matches("[0-9]{1,30}")||publisher==null||publisher.isBlank()
                ||publisher.length()>120||headline==null||headline.isBlank()||headline.length()>2000||summary==null
                ||summary.length()>20000||body==null||body.length()>150000||symbols.size()>1000
                ||symbols.stream().anyMatch(s->!s.matches("[A-Z][A-Z0-9./-]{0,19}"))
                ||publishedAt==null||updatedAt==null||fetchedAt==null||publishedAt.isAfter(updatedAt)||updatedAt.isAfter(fetchedAt)
                ||rawSha256==null||!rawSha256.matches("[a-f0-9]{64}")||contentSha256==null||!contentSha256.matches("[a-f0-9]{64}"))
            throw new IllegalArgumentException("Invalid news source/version");
        canonicalUrl=canonical(canonicalUrl);
        if(!contentSha256.equals(contentHash(sourceId,publisher,canonicalUrl,headline,summary,body,symbols,publishedAt)))
            throw new IllegalArgumentException("News content hash mismatch");
    }
    public static NewsArticle create(String sourceId,String publisher,URI url,String headline,String summary,String html,
            Set<String> symbols,Instant publishedAt,Instant updatedAt,Instant fetchedAt,String rawSha256) {
        var doc=Jsoup.parse(html==null?"":html);doc.select("script,style,noscript").remove();
        String body=doc.text(),abstractText=Jsoup.parse(summary==null?"":summary).text();
        var canonical=canonical(url);
        if(symbols==null||sourceId==null||publisher==null||headline==null||publishedAt==null)
            throw new IllegalArgumentException("Invalid news fields");
        return new NewsArticle("alpaca",sourceId,publisher,canonical,headline,abstractText,body,symbols,publishedAt,updatedAt,
            fetchedAt,rawSha256,contentHash(sourceId,publisher,canonical,headline,abstractText,body,symbols,publishedAt));
    }
    private static String contentHash(String sourceId,String publisher,URI canonical,String headline,String summary,String body,
            Set<String> symbols,Instant publishedAt) {
        // Length-prefix fields avoid collisions; updated/fetched metadata alone is not a new article body.
        String content=List.of(sourceId,publisher,canonical.toString(),headline,summary,body,
                publishedAt.toString(),String.join(",",symbols.stream().sorted().toList())).stream().map(s->s.length()+":"+s)
            .collect(java.util.stream.Collectors.joining());
        return EligibleEvidenceStore.sha256(content);
    }
    public static URI canonical(URI uri) {
        if(uri==null||!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null
                ||uri.getPort()!=-1||!uri.getHost().matches("(?i)[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,63}"))
            throw new IllegalArgumentException("Invalid public news URL");
        var query=uri.getRawQuery();var kept=new ArrayList<String>();
        if(query!=null)for(String part:query.split("&")){
            var key=URLDecoder.decode(part.split("=",2)[0],StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
            if(!key.startsWith("utm_")&&!Set.of("fbclid","gclid").contains(key))kept.add(part);
        }
        return URI.create("https://"+uri.getHost().toLowerCase(Locale.ROOT)+(uri.getRawPath().isEmpty()?"/":uri.getRawPath())
            +(kept.isEmpty()?"":"?"+String.join("&",kept))).normalize();
    }
    public enum Relation {BEFORE_WINDOW,IN_PRICE_WINDOW,AFTER_PRICE_WINDOW}
    public Relation relationTo(Instant start,Instant end) {
        if(start==null||end==null||!start.isBefore(end))throw new IllegalArgumentException("Invalid observed price window");
        return publishedAt.isAfter(end)?Relation.AFTER_PRICE_WINDOW:publishedAt.isBefore(start)?Relation.BEFORE_WINDOW:Relation.IN_PRICE_WINDOW;
    }
    @Override public String toString(){return "NewsArticle[provider="+provider+",sourceId="+sourceId+",contentSha256="+contentSha256+"]";}
}
