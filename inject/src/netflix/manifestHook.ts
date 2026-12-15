import { extractTracks, type SubtitleTrack } from './tracks';

/**
 * Wraps JSON.parse so we see the playback manifest Netflix downloads for each episode.
 * The parsed value is always returned unchanged; our callback can never break Netflix.
 */
export function installManifestHook(
  onTracks: (tracks: SubtitleTrack[], manifest: unknown) => void,
  json: JSON = JSON,
): void {
  const original = json.parse.bind(json);
  json.parse = function patchedParse(text: string, reviver?: (this: unknown, key: string, value: unknown) => unknown) {
    const result = original(text, reviver);
    try {
      const tracks = extractTracks(result);
      if (tracks && tracks.length > 0) onTracks(tracks, result);
    } catch {
      // ignore: diagnostics will show the manifest check as pending
    }
    return result;
  } as JSON['parse'];
}
