package com.casintake.pipeline;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class QuoteLocatorTest {

    private QuoteLocator locator;

    @BeforeEach
    void setUp() {
        locator = new QuoteLocator();
    }

    // ── norm() unit tests ─────────────────────────────────────────────────────

    @Test void norm_lowercases()           { assertThat(QuoteLocator.norm("AMOXICILLIN")).isEqualTo("amoxicillin"); }
    @Test void norm_collapsesDoubleSpace() { assertThat(QuoteLocator.norm("hello  world")).isEqualTo("hello world"); }
    @Test void norm_collapsesLineBreak()   { assertThat(QuoteLocator.norm("hello\nworld")).isEqualTo("hello world"); }
    @Test void norm_replacesEnDash()       { assertThat(QuoteLocator.norm("54\u2013year")).isEqualTo("54-year"); }
    @Test void norm_replacesEmDash()       { assertThat(QuoteLocator.norm("a\u2014b")).isEqualTo("a-b"); }
    @Test void norm_replacesCurlyApost()   { assertThat(QuoteLocator.norm("it\u2019s")).isEqualTo("it's"); }
    @Test void norm_stripsTrailingDot()    { assertThat(QuoteLocator.norm("hello.")).isEqualTo("hello"); }
    @Test void norm_stripsMultipleTrailingDots() { assertThat(QuoteLocator.norm("etc...")).isEqualTo("etc"); }
    @Test void norm_keepsMidDot()          { assertThat(QuoteLocator.norm("M.K.")).isEqualTo("m.k"); }
    @Test void norm_trimsWhitespace()      { assertThat(QuoteLocator.norm("  hello  ")).isEqualTo("hello"); }

    // ── locate() — happy path ─────────────────────────────────────────────────

    @Test
    void locate_simpleMatch() {
        // "Patient took " = 13 chars (indices 0-12), "amoxicillin 500 mg" starts at 13
        Location loc = locator.locate("Patient took amoxicillin 500 mg.", "amoxicillin 500 mg").orElseThrow();
        assertThat(loc.start()).isEqualTo(13);
        assertThat(loc.end()).isEqualTo(31);
    }

    @Test
    void locate_caseInsensitive() {
        // "AMOXICILLIN" in doc, lowercase in quote
        Location loc = locator.locate("She took AMOXICILLIN daily.", "amoxicillin").orElseThrow();
        assertThat(loc.start()).isEqualTo(9);
        assertThat(loc.end()).isEqualTo(20);
    }

    @Test
    void locate_doubleSpacesInQuote() {
        // Quote model returns with collapsed spaces; document has double space
        Location loc = locator.locate("She took  the drug.", "She took the drug").orElseThrow();
        assertThat(loc.start()).isEqualTo(0);
        assertThat(loc.end()).isEqualTo(18);  // up to and including "drug" (not '.')
    }

    @Test
    void locate_lineBreakBridgedByQuote() {
        String doc = "She took\namoxicillin.";
        Location loc = locator.locate(doc, "She took amoxicillin").orElseThrow();
        assertThat(loc.start()).isEqualTo(0);
        assertThat(loc.end()).isEqualTo(20);  // includes the '.' via trailing strip? No: "amoxicillin." norm = "amoxicillin", quote norm = "she took amoxicillin" — the period is NOT in the quote so end stops before '.'
        // "She took\namoxicillin" ends at position 20 (before '.')
    }

    @Test
    void locate_lineBreak_endIsBeforeTrailingPeriod() {
        String doc   = "She took\namoxicillin.";
        String quote = "She took amoxicillin";
        Location loc = locator.locate(doc, quote).orElseThrow();
        // norm(doc[0:20]) = "she took amoxicillin" = norm(quote) ✓
        assertThat(QuoteLocator.norm(doc.substring(loc.start(), loc.end())))
                .isEqualTo(QuoteLocator.norm(quote));
    }

    @Test
    void locate_curlyApostropheInDocument() {
        // Document uses curly apostrophe; quote uses straight
        String doc   = "patient\u2019s reaction";
        Location loc = locator.locate(doc, "patient's reaction").orElseThrow();
        assertThat(loc.start()).isEqualTo(0);
        assertThat(loc.end()).isEqualTo(18);
    }

    @Test
    void locate_enDashInDocument() {
        // Document uses en dash; quote uses hyphen
        String doc   = "54\u2013year-old";
        Location loc = locator.locate(doc, "54-year-old").orElseThrow();
        assertThat(loc.start()).isEqualTo(0);
        // en dash is 1 code point, so "54–year-old" = 11 code points, end=11
        assertThat(loc.end()).isEqualTo(11);
    }

    @Test
    void locate_trailingFullStopInQuote() {
        // The model returns a quote that ends with '.'; locator strips it and finds the span
        String doc   = "She was admitted for observation. She recovered.";
        Location loc = locator.locate(doc, "was admitted for observation.").orElseThrow();
        // norm("was admitted for observation.") = "was admitted for observation"
        // span should end at 'n' in "observation", before '.'
        assertThat(loc.start()).isEqualTo(4);
        assertThat(loc.end()).isEqualTo(32);
    }

    @Test
    void locate_firstOccurrenceChosen() {
        String doc   = "amoxicillin and amoxicillin";
        Location loc = locator.locate(doc, "amoxicillin").orElseThrow();
        assertThat(loc.start()).isEqualTo(0);
        assertThat(loc.end()).isEqualTo(11);
    }

    // ── locate() — rejection cases ────────────────────────────────────────────

    @Test
    void locate_notFound_returnsEmpty() {
        assertThat(locator.locate("Patient took amoxicillin.", "penicillin")).isEmpty();
    }

    @Test
    void locate_quoteFewerThan3Chars_returnsEmpty() {
        assertThat(locator.locate("Patient took amoxicillin.", "am")).isEmpty();
    }

    @Test
    void locate_emptyQuote_returnsEmpty() {
        assertThat(locator.locate("Patient took amoxicillin.", "")).isEmpty();
    }

    @Test
    void locate_nullQuote_returnsEmpty() {
        assertThat(locator.locate("Patient took amoxicillin.", null)).isEmpty();
    }

    // ── countOccurrences ─────────────────────────────────────────────────────

    @Test
    void countOccurrences_once() {
        assertThat(locator.countOccurrences("She took amoxicillin.", "amoxicillin")).isEqualTo(1);
    }

    @Test
    void countOccurrences_twice() {
        assertThat(locator.countOccurrences("amoxicillin and amoxicillin", "amoxicillin")).isEqualTo(2);
    }

    @Test
    void countOccurrences_notFound() {
        assertThat(locator.countOccurrences("She took amoxicillin.", "penicillin")).isEqualTo(0);
    }

    // ── emoji: code-point offsets differ from char indexes ───────────────────

    @Test
    void locate_emojiBeforeQuote_returnsCodePointOffsets() {
        // "😀 amoxicillin 500 mg" — emoji is 2 Java chars but 1 code point
        // "amoxicillin 500 mg" starts at Java-char index 3, but code-point offset 2
        String doc   = "\uD83D\uDE00 amoxicillin 500 mg";
        Location loc = locator.locate(doc, "amoxicillin 500 mg").orElseThrow();
        assertThat(loc.start()).isEqualTo(2);  // 1 cp for emoji + 1 cp for space
        assertThat(loc.end()).isEqualTo(20);   // 2 + 18 chars (all BMP)
    }

    @Test
    void locate_nonBreakingSpaceInDocument() {
        // U+00A0 is in Python's str.isspace() but not in Java's Character.isWhitespace();
        // it must collapse like a regular space so the quote with a plain space still matches.
        String doc   = "Patient\u00A0took drug";   // non-breaking space between words
        Location loc = locator.locate(doc, "Patient took drug").orElseThrow();
        assertThat(loc.start()).isEqualTo(0);
        assertThat(loc.end()).isEqualTo(17);  // "Patient" (7) + NBSP (1) + "took drug" (9) = 17 chars
    }

    @Test
    void norm_nonBreakingSpaceCollapsedLikeSpace() {
        // U+00A0 must be treated as whitespace by norm()
        assertThat(QuoteLocator.norm("hello\u00A0world")).isEqualTo("hello world");
    }



    @Test
    void locate_crlfDocument_countsCarriageReturnAndLineFeedAsTwoCodePoints() {
        // CRLF is 2 code points; offsets after a \r\n are 2 higher than after a \n
        // Document: "Line one\r\nLine two" — quote spans the line break
        String doc   = "Line one\r\nLine two";
        Location loc = locator.locate(doc, "Line one Line two").orElseThrow();
        assertThat(loc.start()).isEqualTo(0);
        // "Line one\r\nLine two" = 18 chars, all BMP, so code-point offsets = char offsets
        assertThat(loc.end()).isEqualTo(18);
    }

    @Test
    void locate_crlfVsLf_differentOffsets() {
        // With LF: "before\ntarget" — 'target' starts at code point 7
        // With CRLF: "before\r\ntarget" — 'target' starts at code point 8
        String docLf   = "before\ntarget";
        String docCrlf = "before\r\ntarget";
        int startLf   = locator.locate(docLf,   "target").orElseThrow().start();
        int startCrlf = locator.locate(docCrlf, "target").orElseThrow().start();
        assertThat(startCrlf).isEqualTo(startLf + 1);
    }

    // ── locateExpanding() — short quotes ─────────────────────────────────────

    @Test
    void locateExpanding_shortQuoteNotFound_returnsEmpty() {
        // "xy" is not in the document, so expansion must not be attempted
        assertThat(locator.locateExpanding("Patient took amoxicillin 500 mg.", "xy")).isEmpty();
    }

    @Test
    void locateExpanding_normalQuote_behavesLikeLocate() {
        // Quote >= 3 chars → delegates to locate
        Location via_locate    = locator.locate(   "Patient took amoxicillin.", "amoxicillin").orElseThrow();
        Location via_expanding = locator.locateExpanding("Patient took amoxicillin.", "amoxicillin").orElseThrow();
        assertThat(via_expanding.start()).isEqualTo(via_locate.start());
        assertThat(via_expanding.end()).isEqualTo(via_locate.end());
    }

    @Test
    void locateExpanding_mg_expandsToPrecedingWord_50mg() {
        // "mg" (2 chars) is found → expand left to include "50" → "50 mg"
        String doc = "She took 50 mg daily.";
        //            01234567890123456789
        //            "50 mg" at [9, 14)
        Location loc = locator.locateExpanding(doc, "mg").orElseThrow();
        int javaStart = Character.offsetByCodePoints(doc, 0, loc.start());
        int javaEnd   = Character.offsetByCodePoints(doc, 0, loc.end());
        assertThat(doc.substring(javaStart, javaEnd)).isEqualTo("50 mg");
    }

    @Test
    void locateExpanding_shortAtStartOfDocument_expandsToFollowingWord() {
        // No preceding word; must fall back to following word
        String doc = "mg daily.";
        //            "mg" at [0, 2); no preceding word → expand right to "daily"
        Location loc = locator.locateExpanding(doc, "mg").orElseThrow();
        int javaStart = Character.offsetByCodePoints(doc, 0, loc.start());
        int javaEnd   = Character.offsetByCodePoints(doc, 0, loc.end());
        assertThat(doc.substring(javaStart, javaEnd)).isEqualTo("mg daily");
    }

    @Test
    void locateExpanding_shortQuotePrecedingWordIsSufficient() {
        // "or" (2 chars) in "oral or twice" — preceding word "oral" makes it long enough
        String doc = "Take it oral or twice daily.";
        Location loc = locator.locateExpanding(doc, "or").orElseThrow();
        int start = Character.offsetByCodePoints(doc, 0, loc.start());
        int end   = Character.offsetByCodePoints(doc, 0, loc.end());
        // "oral or" (7 chars) beats the minimum; "or" alone (2) would not
        assertThat(end - start).isGreaterThanOrEqualTo(3);
    }

    @Test
    void locateExpanding_emptyQuote_returnsEmpty() {
        assertThat(locator.locateExpanding("some document text", "")).isEmpty();
    }

    @Test
    void locateExpanding_nullQuote_returnsEmpty() {
        assertThat(locator.locateExpanding("some document text", null)).isEmpty();
    }

    // ── expandSpan() — unit tests ─────────────────────────────────────────────

    @Test
    void expandSpan_addsOnePrecedingWord() {
        // "mg" found at [17,19); preceding word is "500" at [13,16)
        String doc = "Patient took 500 mg daily";
        QuoteLocator ql = new QuoteLocator();
        Location original = new Location(17, 19);   // "mg"
        Location expanded = ql.expandSpan(doc, original, 2).orElseThrow();
        int start = Character.offsetByCodePoints(doc, 0, expanded.start());
        int end   = Character.offsetByCodePoints(doc, 0, expanded.end());
        assertThat(doc.substring(start, end)).isEqualTo("500 mg");
    }

    @Test
    void expandSpan_noPrecedingWord_addsFollowingWord() {
        // "mg" at start of document, no preceding word
        String doc = "mg daily rest";
        QuoteLocator ql = new QuoteLocator();
        Location original = new Location(0, 2);     // "mg"
        Location expanded = ql.expandSpan(doc, original, 2).orElseThrow();
        int start = Character.offsetByCodePoints(doc, 0, expanded.start());
        int end   = Character.offsetByCodePoints(doc, 0, expanded.end());
        assertThat(doc.substring(start, end)).isEqualTo("mg daily");
    }

    @Test
    void expandSpan_maxWordsOne_onlyAddsOnePrecedingWord() {
        // maxWords = 1; should stop after adding one preceding word even if still < 3
        String doc = "a b c";
        QuoteLocator ql = new QuoteLocator();
        Location original = new Location(2, 3);     // "b" (1 char)
        // With maxWords=1 and preceding "a" (1 char): "a b" = 3 chars → sufficient
        Location expanded = ql.expandSpan(doc, original, 1).orElseThrow();
        int start = Character.offsetByCodePoints(doc, 0, expanded.start());
        int end   = Character.offsetByCodePoints(doc, 0, expanded.end());
        assertThat(doc.substring(start, end)).isEqualTo("a b");
    }

    // ── D01.txt integration: five quotes from EXAMPLE-output-D01.json ────────

    @Test
    void locate_d01_fiveExampleQuotes() throws Exception {
        Path docPath = Path.of("../documents/D01.txt");
        assumeTrue(Files.exists(docPath), "Skipping: ../documents/D01.txt not found");

        // Files.readString uses no newline translation; CRLF stays CRLF if present
        String doc = Files.readString(docPath, StandardCharsets.UTF_8);

        record Expected(String quote, int start, int end) {}
        Expected[] cases = {
            new Expected("Leeds, United Kingdom",                   45,   66),
            new Expected("Date: 10 March 2026",                    68,   87),
            new Expected("54-year-old",                           288,  299),
            new Expected("amoxicillin 500 mg capsules",           373,  400),
            new Expected("one capsule orally three times daily",  402,  438),
        };

        for (Expected e : cases) {
            Optional<Location> loc = locator.locate(doc, e.quote());
            assertThat(loc)
                    .as("quote: \"%s\"", e.quote())
                    .isPresent();
            assertThat(loc.get().start())
                    .as("start of \"%s\"", e.quote())
                    .isEqualTo(e.start());
            assertThat(loc.get().end())
                    .as("end of \"%s\"", e.quote())
                    .isEqualTo(e.end());
        }
    }
}
