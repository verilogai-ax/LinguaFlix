import { cueIndexAt } from '../src/subtitles/cueIndexAt';

test('cueIndexAt finds containing cue, -1 in gaps and edges', () => {
  const cues = [{ startMs: 1000, endMs: 2000, text: 'a' }, { startMs: 3000, endMs: 4000, text: 'b' }];
  expect(cueIndexAt(cues, 1000)).toBe(0);
  expect(cueIndexAt(cues, 2000)).toBe(-1);
  expect(cueIndexAt(cues, 3500)).toBe(1);
  expect(cueIndexAt(cues, 999)).toBe(-1);
  expect(cueIndexAt([], 0)).toBe(-1);
});
