package com.fitmeet.briefing.generation;

import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Conservative literal check; human review still decides whether a matched figure has the right meaning. */
final class SourceNumberGuard {
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}])\\d[\\d,]*(?:\\.\\d+)?%?");
    private static final Pattern FIGURE = Pattern.compile(
            "(?:\\$\\s*\\d[\\d,]*(?:\\.\\d+)?|(?<![\\p{L}\\p{N}])\\d[\\d,]*(?:\\.\\d+)?%)");
    private static final Pattern REVENUE = Pattern.compile(
            "(?is)\\brevenues?\\b[^.!?]{0,100}?\\$\\s*(\\d[\\d,]*(?:\\.\\d+)?)");

    private SourceNumberGuard() {}

    static void verify(String summary, List<Long> citationIds, List<Evidence> evidence) {
        var cited = evidence.stream().filter(item -> citationIds.contains(item.chunkId())).toList();
        var sourceNumbers = new HashSet<String>();
        var revenueNumbers = new HashSet<String>();
        var sourceFigures = new HashSet<String>();
        for (Evidence item : cited) {
            var numbers = NUMBER.matcher(item.text());
            while (numbers.find()) sourceNumbers.add(normalize(numbers.group()));
            var figures = FIGURE.matcher(item.text());
            while (figures.find()) sourceFigures.add(normalize(figures.group()).replace(" ", ""));
            var revenue = REVENUE.matcher(item.text());
            while (revenue.find()) revenueNumbers.add(normalize(revenue.group(1)));
        }
        var summaryNumbers = new HashSet<String>();
        var summaryFigures = new HashSet<String>();
        var figures = FIGURE.matcher(summary);
        while (figures.find()) {
            String figure = normalize(figures.group()).replace(" ", "");
            if (!sourceFigures.contains(figure))
                throw new IllegalStateException("Briefing figure or unit absent from cited evidence; draft not stored");
            summaryFigures.add(figure);
        }
        var numbers = NUMBER.matcher(summary);
        while (numbers.find()) {
            String number = normalize(numbers.group());
            if (!sourceNumbers.contains(number))
                throw new IllegalStateException("Briefing number absent from cited evidence; draft not stored");
            summaryNumbers.add(number);
        }
        // A report with an explicit revenue amount needs at least one actual amount, not only a vague trend.
        if (!revenueNumbers.isEmpty() && revenueNumbers.stream().noneMatch(summaryNumbers::contains))
            throw new IllegalStateException("Reported revenue figure omitted; draft not stored");
        if (!revenueNumbers.isEmpty() && sourceFigures.size() >= 2 && summaryFigures.size() < 2)
            throw new IllegalStateException("Material comparison figure omitted; draft not stored");
    }

    private static String normalize(String number) {
        return number.replace(",", "");
    }
}
