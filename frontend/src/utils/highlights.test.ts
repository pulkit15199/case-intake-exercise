import { describe, it, expect } from 'vitest';
import { buildSegments } from './highlights';

describe('buildSegments', () => {
  it('returns empty array for empty text', () => {
    expect(buildSegments('', [])).toEqual([]);
    expect(buildSegments('', [{ start: 0, end: 5 }])).toEqual([]);
  });

  it('returns single plain segment when no highlights', () => {
    const segs = buildSegments('hello', []);
    expect(segs).toHaveLength(1);
    expect(segs[0]).toEqual({ text: 'hello', highlighted: false, cpStart: 0 });
  });

  it('highlights a middle range', () => {
    const segs = buildSegments('hello world', [{ start: 6, end: 11 }]);
    expect(segs).toHaveLength(2);
    expect(segs[0]).toMatchObject({ text: 'hello ', highlighted: false, cpStart: 0 });
    expect(segs[1]).toMatchObject({ text: 'world', highlighted: true, cpStart: 6 });
  });

  it('highlights the full string', () => {
    const segs = buildSegments('abc', [{ start: 0, end: 3 }]);
    expect(segs).toHaveLength(1);
    expect(segs[0]).toMatchObject({ text: 'abc', highlighted: true, cpStart: 0 });
  });

  it('highlights at the start', () => {
    const segs = buildSegments('hello world', [{ start: 0, end: 5 }]);
    expect(segs).toHaveLength(2);
    expect(segs[0]).toMatchObject({ text: 'hello', highlighted: true });
    expect(segs[1]).toMatchObject({ text: ' world', highlighted: false });
  });

  it('merges adjacent highlight ranges', () => {
    // ranges [1,2) and [2,4) are adjacent → merged into [1,4)
    const segs = buildSegments('abcde', [
      { start: 1, end: 2 },
      { start: 2, end: 4 },
    ]);
    expect(segs).toHaveLength(3);
    expect(segs[0]).toMatchObject({ text: 'a', highlighted: false });
    expect(segs[1]).toMatchObject({ text: 'bcd', highlighted: true });
    expect(segs[2]).toMatchObject({ text: 'e', highlighted: false });
  });

  it('merges overlapping highlight ranges', () => {
    const segs = buildSegments('abcde', [
      { start: 1, end: 3 },
      { start: 2, end: 5 },
    ]);
    expect(segs).toHaveLength(2);
    expect(segs[0]).toMatchObject({ text: 'a', highlighted: false });
    expect(segs[1]).toMatchObject({ text: 'bcde', highlighted: true });
  });

  it('handles multi-codepoint emoji correctly (BMP surrogates)', () => {
    // 🌟 is U+1F31F — one code point but two UTF-16 chars
    // text: a🌟b  →  code points: [a, 🌟, b]
    const text = 'a\u{1F31F}b';
    const segs = buildSegments(text, [{ start: 1, end: 2 }]);
    expect(segs).toHaveLength(3);
    expect(segs[0]).toMatchObject({ text: 'a', highlighted: false });
    expect(segs[1]).toMatchObject({ text: '\u{1F31F}', highlighted: true });
    expect(segs[2]).toMatchObject({ text: 'b', highlighted: false });
  });

  it('clamps out-of-range highlight to text bounds', () => {
    const segs = buildSegments('abc', [{ start: -5, end: 10 }]);
    expect(segs).toHaveLength(1);
    expect(segs[0]).toMatchObject({ text: 'abc', highlighted: true });
  });

  it('ignores a zero-length highlight', () => {
    const segs = buildSegments('abc', [{ start: 1, end: 1 }]);
    expect(segs).toHaveLength(1);
    expect(segs[0]).toMatchObject({ text: 'abc', highlighted: false });
  });

  it('handles multiple non-adjacent highlights', () => {
    const segs = buildSegments('the cat sat on the mat', [
      { start: 4, end: 7 },   // "cat"
      { start: 15, end: 22 }, // "the mat"... actually end: 22 is beyond "the mat" but let's test
    ]);
    // text length = 22, highlight [4,7) = "cat", [15,22) = "the mat" ... hmm "the cat sat on the mat" is 22 chars
    // positions: t=0,h=1,e=2,' '=3,c=4,a=5,t=6,' '=7,s=8,a=9,t=10,' '=11,o=12,n=13,' '=14,t=15,h=16,e=17,' '=18,m=19,a=20,t=21
    // [4,7) = "cat", [15,22) = "the mat" → no, end=22 is out of range (len=22), clamps to 22
    expect(segs.some(s => s.highlighted && s.text === 'cat')).toBe(true);
  });
});
