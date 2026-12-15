import { SubtitleSession } from '../src/session';
import { installManifestHook } from '../src/netflix/manifestHook';
import type { SubtitleTrack } from '../src/netflix/tracks';
import { read } from './helpers';

const track = (language: string): SubtitleTrack => ({ language, label: language, forced: false, urls: { webvtt: `u/${language}` } });
const tracksA = [track('en'), track('ko')];
const tracksB = [track('ja'), track('ko')];

test('reset clears previous episode cues and stores new tracks', () => {
  const s = new SubtitleSession();
  s.reset(tracksA);
  s.setCues('en', [{ startMs: 0, endMs: 1000, text: 'old' }]);
  s.reset(tracksB);
  expect(s.linesAt(500, 'en')).toEqual({ learn: null, ko: null });
  expect(s.tracks).toBe(tracksB);
});
test('linesAt returns learn and ko lines at same time', () => {
  const s = new SubtitleSession();
  s.reset(tracksA);
  s.setCues('en', [{ startMs: 0, endMs: 1000, text: 'Hi' }]);
  s.setCues('ko', [{ startMs: 100, endMs: 900, text: '안녕' }]);
  expect(s.linesAt(500, 'en')).toEqual({ learn: 'Hi', ko: '안녕' });
  expect(s.linesAt(50, 'en')).toEqual({ learn: 'Hi', ko: null });
});
test('manifest hook passes result through and reports tracks', () => {
  const fakeJson = { parse: JSON.parse, stringify: JSON.stringify } as JSON;
  const got: SubtitleTrack[][] = [];
  installManifestHook(t => got.push(t), fakeJson);
  expect(fakeJson.parse('{"a":1}')).toEqual({ a: 1 });
  const parsed = fakeJson.parse(read('manifest.json'));
  expect(parsed.result.movieId).toBe(80000001);
  expect(got).toHaveLength(1);
  expect(got[0]).toHaveLength(5);
});
test('manifest hook survives a throwing callback', () => {
  const fakeJson = { parse: JSON.parse, stringify: JSON.stringify } as JSON;
  installManifestHook(() => { throw new Error('boom'); }, fakeJson);
  expect(fakeJson.parse(read('manifest.json')).version).toBe(2);
});
test('manifest hook passes the parsed manifest as second argument', () => {
  const fakeJson = { parse: JSON.parse, stringify: JSON.stringify } as JSON;
  const ids: unknown[] = [];
  installManifestHook((_t, manifest) => ids.push((manifest as { result: { movieId: number } }).result.movieId), fakeJson);
  fakeJson.parse(read('manifest.json'));
  expect(ids).toEqual([80000001]);
});
