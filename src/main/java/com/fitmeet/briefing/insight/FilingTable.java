package com.fitmeet.briefing.insight;

import java.util.*;
import org.jsoup.nodes.Element;

/** Expands a bounded HTML table grid without losing rowspan/colspan headers and row/column coordinates. */
public record FilingTable(int ordinal, String context, List<List<String>> rows) {
    public static List<FilingTable> read(org.jsoup.nodes.Document document) {
        var result = new ArrayList<FilingTable>(); int ordinal = 0;
        for (var table : document.select("table")) {
            ordinal++;
            if(table.getAllElements().stream().anyMatch(e->e!=table&&e.normalName().equals("table"))) continue;
            if(table.parents().stream().anyMatch(FilingTable::hidden)||hidden(table)) continue;
            var grid = new ArrayList<List<String>>(); int row = 0;
            for (var tr : table.select("tr")) {
                ensure(grid,row,0); int column = 0;
                for (var cell : tr.children()) {
                    if (!Set.of("td","th").contains(cell.normalName())) continue;
                    while (column < grid.get(row).size() && grid.get(row).get(column) != null) column++;
                    int rs = span(cell,"rowspan"), cs = span(cell,"colspan");
                    if (row + rs > 3000 || column + cs > 250) throw new IllegalArgumentException("Financial table exceeds grid budget");
                    String text = cell.text().replace('\u00a0',' ').replaceAll("\\s+"," ").trim();
                    for (int y=row;y<row+rs;y++) for (int x=column;x<column+cs;x++) {
                        ensure(grid,y,x);
                        if (grid.get(y).get(x) != null) throw new IllegalArgumentException("Overlapping table spans");
                        grid.get(y).set(x,text);
                    }
                    column += cs;
                }
                row++;
            }
            int width = grid.stream().mapToInt(List::size).max().orElse(0);
            for (var line : grid) { while (line.size() < width) line.add(""); line.replaceAll(s -> s == null ? "" : s); }
            var before = new ArrayList<String>(); Element cursor = table;
            for (int depth=0;depth<3;depth++) {
                var prev = cursor.previousElementSibling();
                for (int n=0;n<5 && prev != null;n++,prev=prev.previousElementSibling()) {
                    if (prev.normalName().equals("table") || !prev.select("table").isEmpty()) break;
                    if (prev.text().length() < 2000) before.add(0,prev.text());
                }
                if (cursor.parent() == null || cursor.parent().normalName().equals("body")) break;
                cursor = cursor.parent();
            }
            result.add(new FilingTable(ordinal,String.join(" / ",before),grid));
        }
        return List.copyOf(result);
    }
    private static int span(Element cell,String name) {
        if (!cell.hasAttr(name)) return 1;
        try { int value=Integer.parseInt(cell.attr(name)); if(value<1||value>250) throw new NumberFormatException(); return value; }
        catch(NumberFormatException e) { throw new IllegalArgumentException("Invalid table span"); }
    }
    private static boolean hidden(Element element){String style=element.attr("style").toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+","");return element.hasAttr("hidden")||element.attr("aria-hidden").equals("true")||style.contains("display:none")||style.contains("visibility:hidden");}
    private static void ensure(List<List<String>> grid,int row,int column) {
        while(grid.size()<=row) grid.add(new ArrayList<>());
        while(grid.get(row).size()<=column) grid.get(row).add(null);
    }
}
