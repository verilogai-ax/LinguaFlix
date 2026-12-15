import { extractTracks, pickTrack, pickFormat, availableLearningLanguages } from '../src/netflix/tracks';
import { read } from './helpers';

const m = JSON.parse(read('manifest.json'));

test('extracts tracks, skips none track', () => {
  const t = extractTracks(m)!;
  expect(t.map(x => x.language).sort()).toEqual(['en', 'en', 'ja', 'ko', 'zh-Hans']);
});
test('maps format keys and supports legacy urls[]', () => {
  const t = extractTracks(m)!;
  expect(t.find(x => x.language === 'ja')!.urls).toEqual({ ttml: 'https://cdn.example/ja.ttml' });
  expect(t.find(x => x.language === 'zh-Hans')!.urls).toEqual({ ttml: 'https://cdn.example/zh.xml' });
});
test('accepts top-level timedtexttracks', () => {
  expect(extractTracks({ timedtexttracks: m.result.timedtexttracks })).toHaveLength(5);
});
test('returns null for unrelated JSON', () => {
  expect(extractTracks({ foo: 1 })).toBeNull();
  expect(extractTracks(null)).toBeNull();
  expect(extractTracks('x')).toBeNull();
});
test('pickTrack prefers non-forced', () => expect(pickTrack(extractTracks(m)!, 'en')!.forced).toBe(false));
test('pickTrack zh falls back to zh-Hans', () => expect(pickTrack(extractTracks(m)!, 'zh')!.language).toBe('zh-Hans'));
test('pickTrack returns null when language missing', () => expect(pickTrack(extractTracks(m)!, 'fr')).toBeNull());
test('pickFormat prefers webvtt then ttml', () => {
  expect(pickFormat({ language: 'en', label: '', forced: false, urls: { ttml: 'a', webvtt: 'b' } })).toEqual({ format: 'webvtt', url: 'b' });
  expect(pickFormat({ language: 'en', label: '', forced: false, urls: { ttml: 'a' } })).toEqual({ format: 'ttml', url: 'a' });
  expect(pickFormat({ language: 'en', label: '', forced: false, urls: {} })).toBeNull();
});
test('availableLearningLanguages lists only present ones', () =>
  expect(availableLearningLanguages(extractTracks(m)!)).toEqual(['en', 'ja', 'zh']));
test('availableLearningLanguages empty when only Korean', () =>
  expect(availableLearningLanguages(extractTracks(m)!.filter(t => t.language === 'ko'))).toEqual([]));
