package com.casintake.pipeline;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Locates a quote string inside a document and returns its span as Unicode code-point offsets,
 * matching the convention used by {@code tools/check.py}.
 *
 * <p>The algorithm:
 * <ol>
 *   <li>Normalize the document character-by-character, recording for every character in the
 *       normalized string the Java-char index of the original character it came from.</li>
 *   <li>Normalize the quote with the same function ({@link #norm}).</li>
 *   <li>Search the normalized quote inside the normalized document with
 *       {@link String#indexOf}.</li>
 *   <li>Map the match endpoints back to original Java-char indexes.</li>
 *   <li>Trim any leading/trailing whitespace from the mapped span.</li>
 *   <li>Verify: {@code norm(document.substring(start, end))} must equal the normalized quote;
 *       if it does not (wider span), return empty.</li>
 *   <li>Convert the Java-char indexes to Unicode code-point offsets with
 *       {@link Character#codePointCount}.</li>
 * </ol>
 *
 * <p>Quotes shorter than 3 characters after normalization are rejected immediately.
 * When the quote occurs more than once, the first occurrence is returned;
 * {@link #countOccurrences} lets the caller detect duplicates.
 */
public class QuoteLocator {

    // ── public API ────────────────────────────────────────────────────────────

    /**
     * Locates {@code quote} inside {@code documentText} and returns its span as
     * Unicode code-point offsets, or empty if the quote cannot be located or is too short.
     */
    public Optional<Location> locate(String documentText, String quote) {
        if (quote == null || quote.isBlank()) return Optional.empty();
        String normQuote = norm(quote);
        if (normQuote.length() < 3) return Optional.empty();

        NormResult doc = buildNormDoc(documentText);
        int found = doc.text().indexOf(normQuote);
        if (found < 0) return Optional.empty();

        return spanToLocation(documentText, doc.indexMap(), found, normQuote.length(), normQuote);
    }

    /**
     * Returns the number of non-overlapping occurrences of {@code quote} (after normalization)
     * inside {@code documentText}.  Returns 0 when the quote is too short or not found.
     * The caller should add a note when this returns more than 1.
     */
    public int countOccurrences(String documentText, String quote) {
        if (quote == null || quote.isBlank()) return 0;
        String normQuote = norm(quote);
        if (normQuote.length() < 3) return 0;

        NormResult doc = buildNormDoc(documentText);
        int count = 0;
        int from  = 0;
        while (true) {
            int pos = doc.text().indexOf(normQuote, from);
            if (pos < 0) break;
            count++;
            from = pos + normQuote.length();
        }
        return count;
    }

    // ── normalization ─────────────────────────────────────────────────────────

    /**
     * Normalizes a string the same way {@code tools/check.py}'s {@code norm()} does:
     * replace en/em dash with {@code -}, curly apostrophe with {@code '}, collapse every
     * whitespace run to one space, trim, lower-case with {@link Locale#ROOT}, then strip
     * trailing {@code .} characters.
     * Package-private so tests can verify it directly.
     */
    static String norm(String s) {
        if (s == null) s = "";
        // character-level substitutions
        s = s.replace("\u2013", "-")   // en dash
             .replace("\u2014", "-")   // em dash
             .replace("\u2019", "'");  // right single quotation mark
        // collapse whitespace runs using Unicode-aware \s (matches Python's str.isspace()), trim
        s = s.replaceAll("(?U)\\s+", " ").strip();
        // lower-case
        s = s.toLowerCase(Locale.ROOT);
        // strip trailing '.'
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '.') end--;
        return s.substring(0, end);
    }

    /**
     * Returns {@code true} for every code point that Python's {@code str.isspace()} considers
     * whitespace.  Java's {@link Character#isWhitespace} misses the Unicode "Zs" category
     * (e.g. non-breaking space U+00A0) and U+0085 (NEXT LINE); {@link Character#isSpaceChar}
     * covers the Unicode space separators but not ASCII control whitespace; together with the
     * explicit U+0085 guard they cover the full Unicode White_Space property that Python uses.
     */
    private static boolean isPythonSpace(int cp) {
        return Character.isWhitespace(cp) || Character.isSpaceChar(cp) || cp == '\u0085';
    }


    /**
     * Builds the normalized form of {@code text} and an index map.
     * {@code indexMap[i]} is the Java-char index in {@code text} that produced
     * the character at position {@code i} in the normalized string.
     */
    private NormResult buildNormDoc(String text) {
        int len = text.length();
        // Over-allocate; real length ≤ len (whitespace collapsing can only shrink)
        char[] normChars = new char[len];
        int[]  indexMap  = new int[len];
        int    normLen   = 0;

        // Start as if we have just seen whitespace so leading spaces are dropped
        boolean prevWasSpace = true;

        int i = 0;
        while (i < len) {
            char  c         = text.charAt(i);
            int   cp;       // Unicode code point
            int   cpWidth;  // number of Java chars

            if (Character.isHighSurrogate(c) && i + 1 < len
                    && Character.isLowSurrogate(text.charAt(i + 1))) {
                cp      = Character.toCodePoint(c, text.charAt(i + 1));
                cpWidth = 2;
            } else {
                cp      = c;
                cpWidth = 1;
            }

            // Apply substitutions (all substituted chars are BMP)
            if (cp == '\u2013' || cp == '\u2014') {
                normChars[normLen] = '-';
                indexMap[normLen]  = i;
                normLen++;
                prevWasSpace = false;

            } else if (cp == '\u2019') {
                normChars[normLen] = '\'';
                indexMap[normLen]  = i;
                normLen++;
                prevWasSpace = false;

            } else if (isPythonSpace(cp)) {
                if (!prevWasSpace) {
                    normChars[normLen] = ' ';
                    indexMap[normLen]  = i;
                    normLen++;
                    prevWasSpace = true;
                }
                // else: continue the whitespace run, nothing added

            } else {
                // Case-fold the code point and emit its chars
                int lcCp = Character.toLowerCase(cp);
                if (Character.charCount(lcCp) == 1) {
                    normChars[normLen] = (char) lcCp;
                    indexMap[normLen]  = i;
                    normLen++;
                } else {
                    // Non-BMP code point that remains non-BMP after lower-casing
                    char[] lcChars = Character.toChars(lcCp);
                    normChars[normLen] = lcChars[0];
                    indexMap[normLen]  = i;
                    normLen++;
                    normChars[normLen] = lcChars[1];
                    indexMap[normLen]  = i + 1;  // low-surrogate's own Java-char index
                    normLen++;
                }
                prevWasSpace = false;
            }

            i += cpWidth;
        }

        // Trim trailing space (leading was already suppressed by prevWasSpace=true)
        while (normLen > 0 && normChars[normLen - 1] == ' ') normLen--;

        // Strip trailing '.' (mirrors Python's rstrip("."))
        while (normLen > 0 && normChars[normLen - 1] == '.') normLen--;

        return new NormResult(new String(normChars, 0, normLen), Arrays.copyOf(indexMap, normLen));
    }

    // ── match → Location ─────────────────────────────────────────────────────

    private Optional<Location> spanToLocation(String text, int[] indexMap,
                                               int normStart, int normLen,
                                               String normQuote) {
        // Map the last normalized char back to the original
        int lastNormIdx  = normStart + normLen - 1;
        int lastOrigChar = indexMap[lastNormIdx];

        // origEnd (exclusive): step past the full code point that starts at lastOrigChar
        int origStart = indexMap[normStart];
        int origEnd   = lastOrigChar + Character.charCount(text.codePointAt(lastOrigChar));

        // Trim leading whitespace in the original span
        while (origStart < origEnd && isPythonSpace(text.codePointAt(origStart))) {
            origStart += Character.charCount(text.codePointAt(origStart));
        }

        // Trim trailing whitespace in the original span
        while (origEnd > origStart) {
            int prevCp = text.codePointBefore(origEnd);
            if (!isPythonSpace(prevCp)) break;
            origEnd -= Character.charCount(prevCp);
        }

        if (origStart >= origEnd) return Optional.empty();

        // Verify tightness: norm(span) must equal normQuote exactly
        if (!norm(text.substring(origStart, origEnd)).equals(normQuote)) return Optional.empty();

        // Convert Java-char indexes to Unicode code-point offsets
        int cpStart = Character.codePointCount(text, 0, origStart);
        int cpEnd   = cpStart + Character.codePointCount(text, origStart, origEnd);
        return Optional.of(new Location(cpStart, cpEnd));
    }

    // ── internal record ───────────────────────────────────────────────────────

    /** Normalized text with a parallel array mapping each normalized char to its origin. */
    private record NormResult(String text, int[] indexMap) {}
}
