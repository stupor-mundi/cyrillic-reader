package org.stupormundi.epub2json;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * One rule of a profile that decides whether a block is a heading and of which level. A rule is either a
 * regular expression ({@link #pattern}) or "the whole block is a Roman numeral" ({@link #roman}).
 */
public class HeadingRule {

    /** Default for {@link #maxChars}: headings are short. */
    private static final int DEFAULT_MAX_CHARS = 80;

    /** Default for {@link #joinNextPattern}: a title with no lowercase letters, as in "THE GUIDE.". */
    private static final String DEFAULT_JOIN_PATTERN = "^[^\\p{Ll}]+$";

    /** Level name, for example "part" or "chapter". */
    public String level;

    /**
     * Regular expression searched in the block text. A named group {@code n} holds the number (digits, Roman
     * numeral or number word); without it the heading has no number.
     */
    public String pattern;

    public boolean ignoreCase;

    /** The whole block is a Roman numeral (Cyrillic look-alike letters allowed), optionally with a dot. */
    public boolean roman;

    /** Longest block text, in characters, that can match. */
    public Integer maxChars;

    /**
     * When true, a following block that is not itself a heading and matches {@link #joinNextPattern} is merged
     * into this heading ("CHAPTER I." + "THE GUIDE." becomes "CHAPTER I. THE GUIDE.").
     */
    public boolean joinNext;

    public String joinNextPattern;

    @JsonIgnore
    private Pattern compiled;

    @JsonIgnore
    private Pattern compiledJoin;

    void compile() {
        if (level == null || level.isBlank()) {
            throw new IllegalArgumentException("Heading rule without a level");
        }
        if ((pattern != null) == roman) {
            throw new IllegalArgumentException("Heading rule for '" + level + "' needs exactly one of 'pattern' or 'roman'");
        }
        try {
            if (pattern != null) {
                int flags = Pattern.UNICODE_CASE | (ignoreCase ? Pattern.CASE_INSENSITIVE : 0);
                compiled = Pattern.compile(pattern, flags);
            }
            compiledJoin = Pattern.compile(joinNextPattern != null ? joinNextPattern : DEFAULT_JOIN_PATTERN);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("Bad pattern in heading rule for '" + level + "': " + e.getMessage(), e);
        }
    }

    int maxCharsOrDefault() {
        return maxChars != null ? maxChars : DEFAULT_MAX_CHARS;
    }

    /** The result of a match: whether it matched and the number found, if any. */
    record Match(boolean matched, Integer number) {
        static final Match NO = new Match(false, null);
    }

    Match match(String text) {
        if (compiled == null && compiledJoin == null) {
            compile();
        }
        if (text.length() > maxCharsOrDefault()) {
            return Match.NO;
        }
        if (roman) {
            Integer value = Numerals.parseRoman(text);
            return value == null ? Match.NO : new Match(true, value);
        }
        Matcher matcher = compiled.matcher(text);
        if (!matcher.find()) {
            return Match.NO;
        }
        Integer number = null;
        if (compiled.pattern().contains("(?<n>")) {
            number = Numerals.parse(matcher.group("n"));
        }
        return new Match(true, number);
    }

    boolean titleFits(String text) {
        if (compiledJoin == null) {
            compile();
        }
        return compiledJoin.matcher(text).find();
    }
}
