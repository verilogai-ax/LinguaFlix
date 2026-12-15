import type { Cue } from './types';

/** Index of the cue with startMs <= timeMs < endMs, or -1. Cues must be sorted by startMs. */
export function cueIndexAt(cues: Cue[], timeMs: number): number {
  let lo = 0;
  let hi = cues.length - 1;
  let last = -1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (cues[mid].startMs <= timeMs) {
      last = mid;
      lo = mid + 1;
    } else {
      hi = mid - 1;
    }
  }
  return last >= 0 && timeMs < cues[last].endMs ? last : -1;
}
