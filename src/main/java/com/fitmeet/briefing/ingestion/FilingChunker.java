package com.fitmeet.briefing.ingestion;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

public final class FilingChunker {
    public static final String PARSER_VERSION = "jsoup-2";
    public static final String CHUNK_VERSION = "context-blocks-2";
    public static final int MAX_CHUNKS=10000;
    private FilingChunker() {}

    public static List<String> chunks(byte[] html) {
        var document = Jsoup.parse(new String(html, StandardCharsets.UTF_8));
        document.select("head, script, style, noscript, template, svg, [hidden], [aria-hidden=true]").remove();
        document.getElementsByTag("ix:hidden").remove();
        for (Element styled : document.select("[style]")) {
            String style = styled.attr("style").toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", "");
            if (style.contains("display:none") || style.contains("visibility:hidden")) styled.remove();
        }
        if (document.body() == null) throw new IllegalArgumentException("SEC filing body is missing");
        List<String> blocks = new ArrayList<>();
        var tables=document.select("table");var context=new java.util.IdentityHashMap<Element,String>();
        for(var table:com.fitmeet.briefing.insight.FilingTable.read(document)) {
            String header=table.context()+" | "+table.rows().stream().limit(5).map(r->String.join(" | ",r)).collect(java.util.stream.Collectors.joining(" / "));
            context.put(tables.get(table.ordinal()-1),"Table "+table.ordinal()+" / "+header.substring(0,Math.min(450,header.length()))+" | ");
        }
        String heading="";
        for (Element element : document.body().select("h1, h2, h3, p, li, tr, div")) {
            if(element.normalName().matches("h[123]")) heading=element.text();
            if (!element.tagName().equals("tr") && element.closest("table") != null) continue;
            if (element.tagName().equals("div") && element.children().stream().anyMatch(child ->
                    child.is("p, li, tr, div, h1, h2, h3") || !child.select("p, li, tr, div, h1, h2, h3").isEmpty())) continue;
            String text;
            String prefix="";
            if (element.tagName().equals("tr")) {
                prefix=context.getOrDefault(element.closest("table"),"");
                text = String.join(" | ", element.select("th, td").eachText());
            } else {
                text = element.text();
                if(!heading.isBlank()&&!element.normalName().matches("h[123]")) prefix=heading.substring(0,Math.min(150,heading.length()))+" / ";
            }
            text = text.replaceAll("\\s+", " ").trim();
            if (text.length() < 20 && !element.tagName().equals("tr")) continue;
            while (!text.isEmpty()) {
                int end = Math.min(text.length(), 1500-prefix.length());
                if (end < text.length()) {
                    int space = text.lastIndexOf(' ', end);
                    if (space > 750) end = space;
                }
                blocks.add(prefix+text.substring(0, end));
                text = text.substring(end).trim();
                if (blocks.size() > MAX_CHUNKS) throw new IllegalArgumentException("SEC filing exceeds chunk limit");
            }
        }
        if (blocks.isEmpty()) throw new IllegalArgumentException("SEC filing contains no usable text");
        return List.copyOf(blocks);
    }
}
