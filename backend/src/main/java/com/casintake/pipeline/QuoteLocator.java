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
     * Locates {@code quote} in {@code documentText} and, when the normalized
     * quote is shorter than the minimum length, tries to expand the matched span
     * outward by up to two neighbouring whitespace-separated words (preceding
     * word preferred) until the result meets the minimum length.
     *
     * <p>Returns {@link java.util.Optional#empty()} only when the original quote
     * cannot be found in the document at all.  <em>Never</em> expands a quote
     * that was not found.
     */
    public Optional<Location> locateExpanding(String documentText, String quote) {
        if (quote == null || quote.isBlank()) return Optional.empty();
        String normQuote = norm(quote);
        if (normQuote.isEmpty()) return Optional.empty();

        NormResult doc = buildNormDoc(documentText);
        int found = doc.text().indexOf(normQuote);
        if (found < 0) return Optional.empty();         // not found — never expand

        Optional<Location> rawLoc = spanToLocation(
                documentText, doc.indexMap(), found, normQuote.length(), normQuote);
        if (rawLoc.isEmpty()) return Optional.empty();

        if (normQuote.length() >= 3) {
            return rawLoc;                               // normal length — no expansion
        }

        // Quote is too short; try expanding by at most 2 extra words, preceding first.
        return expandSpan(documentText, rawLoc.get(), 2);
    }

    /**
     * Expands {@code location} in {@code documentText} by adding up to
     * {@code maxWords} neighbouring whitespace-separated words, trying the
     * word immediately before the span first.  Returns the expanded location
     * (trimmed), or the original location if no neighbouring word is available.
     * Package-private so unit tests can call it directly.
     */
    Optional<Location> expandSpan(String documentText, Location location, int maxWords) {
        int javaStart = Character.offsetByCodePoints(documentText, 0, location.start());
        int javaEnd   = Character.offsetByCodePoints(documentText, 0, location.end());

        int newStart  = javaStart;
        int newEnd    = javaEnd;
        int remaining = maxWords;

        // Preference: preceding word
        if (remaining > 0) {
            int prevStart = findPrecedingWordStart(documentText, javaStart);
            if (prevStart >= 0) {
                newStart = prevStart;
                remaining--;
                if (norm(documentText.substring(newStart, newEnd)).length() >= 3) {
                    return toCodePointLocation(documentText, newStart, newEnd);
                }
            }
        }

        // Still too short — also try the word after the span
        if (remaining > 0) {
            int nextEnd = findFollowingWordEnd(documentText, javaEnd);
            if (nextEnd > javaEnd) {
                newEnd = nextEnd;
            }
        }

        return toCodePointLocation(documentText, newStart, newEnd);
    }

    /**
     * Returns the Java-char index of the start of the word immediately before
     * {@code javaPos} in {@code text} (scanning back past any whitespace first).
     * Returns -1 when there is no word before {@code javaPos}.
     */
    private static int findPrecedingWordStart(String text, int javaPos) {
        int pos = javaPos;
        // Step 1: skip whitespace backward
        while (pos > 0) {
            int cp = text.codePointBefore(pos);
            if (!isPythonSpace(cp)) break;
            pos -= Character.charCount(cp);
        }
        if (pos == 0) return -1;      // only whitespace (or nothing) before javaPos
        // Step 2: scan backward over non-whitespace to reach the word's start
        while (pos > 0) {
            int cp = text.codePointBefore(pos);
            if (isPythonSpace(cp)) break;
            pos -= Character.charCount(cp);
        }
        return pos;
    }

    /**
     * Returns the Java-char index one past the end of the word immediately after
     * {@code javaPos} in {@code text} (scanning forward past any whitespace first).
     * Returns {@code javaPos} when there is no following word.
     */
    private static int findFollowingWordEnd(String text, int javaPos) {
        int pos = javaPos;
        // Step 1: skip whitespace forward
        while (pos < text.length()) {
            int cp = text.codePointAt(pos);
            if (!isPythonSpace(cp)) break;
            pos += Character.charCount(cp);
        }
        if (pos == text.length()) return javaPos;   // only whitespace (or nothing) after
        // Step 2: scan forward over non-whitespace to reach the word's end
        while (pos < text.length()) {
            int cp = text.codePointAt(pos);
            if (isPythonSpace(cp)) break;
            pos += Character.charCount(cp);
        }
        return pos;
    }

    /**
     * Converts raw Java-char indexes to a {@link Location} with Unicode
     * code-point offsets, trimming any leading/trailing whitespace.
     * Returns empty if the trimmed span is empty.
     */
    private Optional<Location> toCodePointLocation(String text, int javaStart, int javaEnd) {
        int start = javaStart;
        int end   = javaEnd;
        while (start < end && isPythonSpace(text.codePointAt(start))) {
            start += Character.charCount(text.codePointAt(start));
        }
        while (end > start) {
            int cp = text.codePointBefore(end);
            if (!isPythonSpace(cp)) break;
            end -= Character.charCount(cp);
        }
        // Strip trailing '.' characters — mirrors norm()'s rstrip('.')
        while (end > start && text.codePointBefore(end) == '.') {
            end--;   // '.' is always one char
        }
        if (start >= end) return Optional.empty();
        int cpStart = Character.codePointCount(text, 0, start);
        int cpEnd   = cpStart + Character.codePointCount(text, start, end);
        return Optional.of(new Location(cpStart, cpEnd));
    }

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
