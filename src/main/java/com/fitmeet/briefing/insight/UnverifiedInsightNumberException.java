package com.fitmeet.briefing.insight;

import java.util.List;
import java.util.regex.Pattern;

/** Bounded numeric clues for private diagnosis; the rejected sentence is never retained. */
final class UnverifiedInsightNumberException extends IllegalStateException {
    enum Field {UNSPECIFIED, CLAIM_TEXT, SECTION_TITLE, TITLE}
    private final List<String> clues;
    private Field field=Field.UNSPECIFIED;
    UnverifiedInsightNumberException(String masked) {
        super("Number not grounded in referenced facts or verified calculation; use number catalog");
        clues=Pattern.compile("[0-9]+(?:[.,][0-9]+)*").matcher(masked).results()
            .map(m->m.group().length()>24?"NUMERIC_TOKEN_TOO_LONG":m.group()).limit(8).toList();
    }
    List<String> clues(){return clues;}
    Field field(){return field;}
    UnverifiedInsightNumberException at(Field value){field=value;return this;}
}
