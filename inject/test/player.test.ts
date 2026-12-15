import { clampSeek, getPlayer } from '../src/netflix/player';

test('clampSeek clamps to 0 and duration', () => {
  expect(clampSeek(3000, -5000, 60000)).toBe(0);
  expect(clampSeek(58000, 5000, 60000)).toBe(60000);
  expect(clampSeek(10000, 5000, 60000)).toBe(15000);
  expect(clampSeek(10000, -5000, 60000)).toBe(5000);
});
test('getPlayer returns null when netflix API absent', () => {
  expect(getPlayer({} as unknown as Window)).toBeNull();
});
test('getPlayer returns null when API throws', () => {
  const win = { netflix: { appContext: { state: { playerApp: { getAPI: () => { throw new Error('x'); } } } } } };
  expect(getPlayer(win as unknown as Window)).toBeNull();
});
test('getPlayer returns null when no session', () => {
  const win = { netflix: { appContext: { state: { playerApp: { getAPI: () => ({ videoPlayer: {
    getAllPlayerSessionIds: () => [], getVideoPlayerBySessionId: () => null } }) } } } } };
  expect(getPlayer(win as unknown as Window)).toBeNull();
});
test('getPlayer wraps the last session player', () => {
  const vp = { getCurrentTime: () => 1234, getDuration: () => 9000, seek: vi.fn() };
  const bySession = vi.fn(() => vp);
  const win = { netflix: { appContext: { state: { playerApp: { getAPI: () => ({ videoPlayer: {
    getAllPlayerSessionIds: () => ['s0', 's1'], getVideoPlayerBySessionId: bySession } }) } } } } };
  const p = getPlayer(win as unknown as Window)!;
  p.seekMs(5000);
  expect(bySession).toHaveBeenCalledWith('s1');
  expect(p.currentTimeMs()).toBe(1234);
  expect(p.durationMs()).toBe(9000);
  expect(vp.seek).toHaveBeenCalledWith(5000);
});
