export type SubtitleFormat = 'webvtt' | 'ttml';
export type LearningLanguage = 'en' | 'ja' | 'zh';

export interface SubtitleTrack {
  language: string;
  label: string;
  forced: boolean;
  urls: Partial<Record<SubtitleFormat, string>>;
}

const FORMAT_KEYS: Record<string, SubtitleFormat> = {
  'webvtt-lssdh-ios8': 'webvtt',
  'dfxp-ls-sdh': 'ttml',
  'imsc1.1': 'ttml',
  simplesdh: 'ttml',
};

const ZH_ORDER = ['zh-Hans', 'zh-Hant', 'zh'];

type Json = Record<string, unknown>;
const isObj = (v: unknown): v is Json => typeof v === 'object' && v !== null && !Array.isArray(v);

function firstUrl(downloadable: unknown): string | undefined {
  if (!isObj(downloadable)) return undefined;
  const byCdn = downloadable.downloadUrls;
  if (isObj(byCdn)) {
    const first = Object.values(byCdn).find(v => typeof v === 'string');
    if (typeof first === 'string') return first;
  }
  const legacy = downloadable.urls;
  if (Array.isArray(legacy) && isObj(legacy[0]) && typeof legacy[0].url === 'string') return legacy[0].url;
  return undefined;
}

export function extractTracks(manifest: unknown): SubtitleTrack[] | null {
  if (!isObj(manifest)) return null;
  const holder = isObj(manifest.result) ? manifest.result : manifest;
  const raw = holder.timedtexttracks;
  if (!Array.isArray(raw)) return null;
  const tracks: SubtitleTrack[] = [];
  for (const t of raw) {
    if (!isObj(t) || t.isNoneTrack || typeof t.language !== 'string') continue;
    const urls: SubtitleTrack['urls'] = {};
    if (isObj(t.ttDownloadables)) {
      for (const [key, value] of Object.entries(t.ttDownloadables)) {
        const format = FORMAT_KEYS[key];
        const url = firstUrl(value);
        if (format && url && !urls[format]) urls[format] = url;
      }
    }
    tracks.push({
      language: t.language,
      label: typeof t.languageDescription === 'string' ? t.languageDescription : t.language,
      forced: Boolean(t.isForcedNarrative),
      urls,
    });
  }
  return tracks;
}

export function pickTrack(tracks: SubtitleTrack[], lang: string): SubtitleTrack | null {
  const candidates = lang === 'zh' ? ZH_ORDER : [lang];
  for (const code of candidates) {
    const matches = tracks.filter(t => t.language === code);
    const best = matches.find(t => !t.forced) ?? matches[0];
    if (best) return best;
  }
  return null;
}

export function pickFormat(track: SubtitleTrack): { format: SubtitleFormat; url: string } | null {
  if (track.urls.webvtt) return { format: 'webvtt', url: track.urls.webvtt };
  if (track.urls.ttml) return { format: 'ttml', url: track.urls.ttml };
  return null;
}

export function availableLearningLanguages(tracks: SubtitleTrack[]): LearningLanguage[] {
  return (['en', 'ja', 'zh'] as const).filter(lang => {
    const track = pickTrack(tracks, lang);
    return track !== null && pickFormat(track) !== null;
  });
}

export function extractMovieId(manifest: unknown): number | null {
  if (!isObj(manifest)) return null;
  const holder = isObj(manifest.result) ? manifest.result : manifest;
  const id = Number(holder.movieId);
  return Number.isFinite(id) && id > 0 ? id : null;
}
