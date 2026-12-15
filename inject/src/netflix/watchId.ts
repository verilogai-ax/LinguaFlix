import type { SubtitleTrack } from './tracks';

export function watchIdFromPath(path: string): number | null {
  const m = /\/watch\/(\d+)/.exec(path);
  return m ? Number(m[1]) : null;
}

/**
 * Returns the manifest for the episode on screen when it differs from the active one.
 * Netflix also parses manifests for previews and the prefetched next episode; those wait in the store.
 */
export function activeManifest(
  store: Map<number, SubtitleTrack[]>,
  path: string,
  activeId: number | null,
): { id: number; tracks: SubtitleTrack[] } | null {
  const id = watchIdFromPath(path);
  if (id === null || id === activeId) return null;
  const tracks = store.get(id);
  return tracks ? { id, tracks } : null;
}
