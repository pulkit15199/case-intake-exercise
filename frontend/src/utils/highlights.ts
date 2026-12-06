/**
 * Code-point-safe text segmentation for rendering highlighted spans.
 *
 * The backend stores provenance offsets as Unicode code-point counts, not
 * JavaScript UTF-16 string indexes.  For ASCII documents the values are the
 * same, but any document containing emoji or other characters outside the BMP
 * will differ.  Array.from(text) produces one element per code point, so
 * slicing that array is always correct.
 */

export interface Highlight {
  /** Inclusive Unicode code-point offset. */
  start: number;
  /** Exclusive Unicode code-point offset. */
  end: number;
}

export interface TextSegment {
  text: string;
  highlighted: boolean;
  /** Code-point index of the first character — used as React key. */
  cpStart: number;
}

/**
 * Splits `text` into segments by applying `highlights`.
 * Adjacent or overlapping ranges are merged automatically.
 * Returns an empty array when `text` is empty.
 */
export function buildSegments(text: string, highlights: Highlight[]): TextSegment[] {
  if (text === '') return [];

  const codePoints = Array.from(text);
  const len = codePoints.length;

  if (highlights.length === 0) {
    return [{ text, highlighted: false, cpStart: 0 }];
  }

  // Build a boolean mask: 1 = highlighted
  const mask = new Uint8Array(len);
  for (const h of highlights) {
    const start = Math.max(0, h.start);
    const end = Math.min(len, h.end);
    for (let i = start; i < end; i++) {
      mask[i] = 1;
    }
  }

  // Walk the mask, emitting one segment per run of same state
  const segments: TextSegment[] = [];
  let i = 0;
  while (i < len) {
    const isHl = mask[i] === 1;
    const start = i;
    while (i < len && (mask[i] === 1) === isHl) i++;
    segments.push({
      text: codePoints.slice(start, i).join(''),
      highlighted: isHl,
      cpStart: start,
    });
  }
  return segments;
}
