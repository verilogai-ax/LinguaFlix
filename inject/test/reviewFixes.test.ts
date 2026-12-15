import { extractMovieId, availableLearningLanguages, type SubtitleTrack } from '../src/netflix/tracks';
import { watchIdFromPath, activeManifest } from '../src/netflix/watchId';
import { clampSeek, getPlayer } from '../src/netflix/player';
import { read } from './helpers';

const m = JSON.parse(read('manifest.json'));
const track = (language: string, urls: SubtitleTrack['urls'] = { webvtt: 'u' }): SubtitleTrack =>
  ({ language, label: language, forced: false, urls });

// Important 1: prefetched / preview manifests must not replace the episode on screen
test('extractMovieId reads result.movieId', () => {
  expect(extractMovieId(m)).toBe(80000001);
  expect(extractMovieId({ movieId: 5 })).toBe(5);
  expect(extractMovieId({ foo: 1 })).toBeNull();
});
test('watchIdFromPath parses /watch/<id>', () => {
  expect(watchIdFromPath('/watch/80000001')).toBe(80000001);
  expect(watchIdFromPath('/kr/watch/80000001?trackId=1')).toBe(80000001);
  expect(watchIdFromPath('/browse')).toBeNull();
});
test('activeManifest picks the manifest of the episode on screen, ignoring prefetched ones', () => {
  const store = new Map<number, SubtitleTrack[]>([[3, [track('en')]], [4, [track('ja')]]]);
  expect(activeManifest(store, '/watch/3', null)).toEqual({ id: 3, tracks: store.get(3) });
  expect(activeManifest(store, '/watch/3', 3)).toBeNull(); // already active: no reset
  expect(activeManifest(store, '/watch/5', 3)).toBeNull(); // not loaded yet
  expect(activeManifest(store, '/browse', 3)).toBeNull();
});

// Important 2: broken player API must be detected, not throw later
test('getPlayer returns null when session player lacks methods or throws', () => {
  const winWith = (vp: unknown) => ({ netflix: { appContext: { state: { playerApp: { getAPI: () => ({ videoPlayer: {
    getAllPlayerSessionIds: () => ['s'], getVideoPlayerBySessionId: () => vp } }) } } } } }) as unknown as Window;
  expect(getPlayer(winWith({ getCurrentTime: () => 1 }))).toBeNull();
  expect(getPlayer(winWith({ getCurrentTime: () => { throw new Error('x'); }, getDuration: () => 1, seek: () => {} }))).toBeNull();
});

// Important 3: unknown duration must not send "+5s" to 0 or NaN
test('clampSeek ignores unknown duration', () => {
  expect(clampSeek(10000, 5000, 0)).toBe(15000);
  expect(clampSeek(10000, 5000, NaN)).toBe(15000);
  expect(clampSeek(3000, -5000, NaN)).toBe(0);
});

// Important 4: a language without a usable subtitle file is not offered
test('availableLearningLanguages excludes tracks with no usable format', () => {
  expect(availableLearningLanguages([track('en', {}), track('ja')])).toEqual(['ja']);
});
