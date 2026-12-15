export interface NetflixPlayer {
  currentTimeMs(): number;
  durationMs(): number;
  seekMs(ms: number): void;
}

/** Clamps to [0, duration]; an unknown duration (0, NaN) only clamps the lower bound. */
export function clampSeek(currentMs: number, deltaMs: number, durationMs: number): number {
  const target = Math.max(currentMs + deltaMs, 0);
  return Number.isFinite(durationMs) && durationMs > 0 ? Math.min(target, durationMs) : target;
}

interface NetflixSessionPlayer {
  getCurrentTime(): number;
  getDuration(): number;
  seek(ms: number): void;
}

/**
 * Wraps Netflix's internal web player API. Never touch <video>.currentTime directly:
 * Netflix's player treats that as tampering and stops playback.
 */
export function getPlayer(win: Window = window): NetflixPlayer | null {
  try {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const videoPlayer = (win as any).netflix?.appContext?.state?.playerApp?.getAPI?.()?.videoPlayer;
    if (!videoPlayer) return null;
    const ids: string[] = videoPlayer.getAllPlayerSessionIds?.() ?? [];
    if (ids.length === 0) return null;
    const p: NetflixSessionPlayer | null = videoPlayer.getVideoPlayerBySessionId(ids[ids.length - 1]);
    if (!p || typeof p.getCurrentTime !== 'function' || typeof p.getDuration !== 'function' || typeof p.seek !== 'function') {
      return null;
    }
    if (!Number.isFinite(p.getCurrentTime())) return null; // probe: throws or returns garbage -> unusable
    return {
      currentTimeMs: () => p.getCurrentTime(),
      durationMs: () => p.getDuration(),
      seekMs: ms => p.seek(ms),
    };
  } catch {
    return null;
  }
}
