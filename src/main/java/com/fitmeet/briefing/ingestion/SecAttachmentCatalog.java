package com.fitmeet.briefing.ingestion;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.jsoup.Jsoup;

/** Only SEC-listed earnings exhibits in the same accession. No external link crawling. */
final class SecAttachmentCatalog {
    static List<SecFiling> select(SecFiling primary,byte[] indexHtml) {
        var result=new LinkedHashMap<String,SecFiling>();
        for(var tr:Jsoup.parse(new String(indexHtml,StandardCharsets.UTF_8)).select("table.tableFile tr")) {
            var cells=tr.select("td"); if(cells.size()<4) continue;
            String description=cells.get(1).text().toLowerCase(Locale.ROOT),type=cells.get(3).text();
            if(!type.matches("EX-99(?:\\.[0-9]+)?")||!description.matches(".*(?:earnings|financial results|press release|results of operations).*")) continue;
            var link=cells.get(2).selectFirst("a[href]");if(link==null) continue;
            String href=link.attr("href"),prefix="/Archives/edgar/data/"+primary.issuer().archiveCik()+"/"+primary.accession().replace("-","")+"/";
            String name=href.startsWith(prefix)?href.substring(prefix.length()):href;
            if(name.equals(primary.documentName())) continue;
            var filing=new SecFiling(primary.issuer(),primary.accession(),primary.form(),primary.acceptedAt(),name);
            result.putIfAbsent(name,filing);
            if(result.size()>4) throw new IllegalArgumentException("Too many earnings exhibits; review filing selection");
        }
        return List.copyOf(result.values());
    }
}
