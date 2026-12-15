import type { Cue } from './subtitles/types';
import { cueIndexAt } from './subtitles/cueIndexAt';
import type { SubtitleTrack } from './netflix/tracks';

/** Subtitle state for the episode currently playing. Reset whenever a new manifest arrives. */
export class SubtitleSession {
  tracks: SubtitleTrack[] = [];
  private cues = new Map<string, Cue[]>();

  reset(tracks: SubtitleTrack[]): void {
    this.tracks = tracks;
    this.cues.clear();
  }

  setCues(lang: string, cues: Cue[]): void {
    this.cues.set(lang, cues);
  }

  hasCues(lang: string): boolean {
    return (this.cues.get(lang)?.length ?? 0) > 0;
  }

  linesAt(timeMs: number, learnLang: string): { learn: string | null; ko: string | null } {
    return { learn: this.lineAt(learnLang, timeMs), ko: this.lineAt('ko', timeMs) };
  }

  private lineAt(lang: string, timeMs: number): string | null {
    const cues = this.cues.get(lang);
    if (!cues) return null;
    const i = cueIndexAt(cues, timeMs);
    return i < 0 ? null : cues[i].text;
  }
}
