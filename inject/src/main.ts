import { installManifestHook } from './netflix/manifestHook';
import { availableLearningLanguages, extractMovieId, pickFormat, pickTrack, type LearningLanguage, type SubtitleTrack } from './netflix/tracks';
import { clampSeek, getPlayer } from './netflix/player';
import { activeManifest } from './netflix/watchId';
import { parseTtml } from './subtitles/parseTtml';
import { parseWebVtt } from './subtitles/parseWebVtt';
import { SubtitleSession } from './session';
import { mountOverlay, type OverlayApi } from './ui/overlay';
import { buildReport, type CheckId, type CheckState } from './diagnostics';

declare global {
  interface Window {
    LinguaFlixAndroid?: { copy(text: string): void };
    __linguaflixLoaded?: boolean;
  }
}

const APP_VERSION = '0.0.3';
const TICK_MS = 250;

function start() {
  if (window.__linguaflixLoaded) return;
  window.__linguaflixLoaded = true;

  const session = new SubtitleSession();
  const checks: Record<CheckId, CheckState> = {
    page: { status: 'ok' },
    playback: { status: 'pending' },
    manifest: { status: 'pending' },
    subtitleFetch: { status: 'pending' },
    seek: { status: 'pending', detail: '⏪/⏩ 버튼을 눌러 보세요' },
  };
  let overlay: OverlayApi | null = null;
  let learnLang: LearningLanguage | null = null;
  let episode = 0;
  let activeId: number | null = null;
  const manifests = new Map<number, SubtitleTrack[]>();

  const pageErrors: string[] = [];
  const recordError = (msg: string) => {
    if (pageErrors.length < 5) pageErrors.push(msg.slice(0, 160));
    overlay?.setReport(report());
  };
  window.addEventListener('error', e => recordError(e.message || String(e.error)));
  window.addEventListener('unhandledrejection', e => recordError(`Promise: ${String(e.reason)}`));
  const platformInfo = () => {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const uad = (navigator as any).userAgentData;
    return uad ? `${uad.platform} (mobile: ${uad.mobile})` : '정보 없음';
  };
  const report = () => buildReport(checks, {
    userAgent: navigator.userAgent, appVersion: APP_VERSION,
    url: location.pathname, platform: platformInfo(), errors: pageErrors,
  });
  const setCheck = (id: CheckId, state: CheckState) => {
    checks[id] = state;
    overlay?.setReport(report());
  };

  async function loadLang(lang: string, ep: number) {
    const track = pickTrack(session.tracks, lang);
    const source = track && pickFormat(track);
    if (!source) {
      setCheck('subtitleFetch', { status: 'fail', detail: `${lang} 자막 파일 형식을 지원하지 않음` });
      return;
    }
    try {
      const res = await fetch(source.url);
      const text = await res.text();
      if (ep !== episode) return; // a newer episode started meanwhile
      const cues = source.format === 'webvtt' ? parseWebVtt(text) : parseTtml(text);
      session.setCues(lang, cues);
      const counts = [learnLang, 'ko']
        .filter((l): l is string => !!l && session.hasCues(l))
        .map(l => `${l} 로드됨`);
      setCheck('subtitleFetch', cues.length > 0
        ? { status: 'ok', detail: `${counts.join(', ')} · ${lang} ${cues.length}줄 (${source.format})` }
        : { status: 'fail', detail: `${lang} 자막이 비어 있음 (${source.format})` });
    } catch (e) {
      setCheck('subtitleFetch', { status: 'fail', detail: `${lang} 받기 오류: ${String(e)}` });
    }
  }

  function onTracks(tracks: SubtitleTrack[]) {
    episode += 1;
    session.reset(tracks);
    const langs = availableLearningLanguages(tracks);
    if (!learnLang || !langs.includes(learnLang)) learnLang = langs[0] ?? null;
    setCheck('manifest', { status: 'ok', detail: tracks.map(t => t.language + (t.forced ? '(강제)' : '')).join(', ') });
    overlay?.setLanguages(langs, learnLang);
    if (learnLang) void loadLang(learnLang, episode);
    void loadLang('ko', episode);
  }

  // Netflix also parses manifests for hover previews and the prefetched next episode,
  // so store them by title id and switch only when /watch/<id> on screen matches.
  installManifestHook((tracks, manifest) => {
    const id = extractMovieId(manifest);
    if (id !== null) manifests.set(id, tracks);
    syncActiveManifest();
    if (activeId === null) {
      // Shown on device if the /watch id and manifest ids never match, so we can see why.
      setCheck('manifest', { status: 'pending', detail: `받은 작품 ID ${[...manifests.keys()].join(',')} / 화면 ${location.pathname}` });
    }
  });

  function syncActiveManifest() {
    const next = activeManifest(manifests, location.pathname, activeId);
    if (!next) return;
    activeId = next.id;
    onTracks(next.tracks);
  }

  function onSeek(deltaMs: number) {
    const player = getPlayer();
    if (!player) {
      setCheck('seek', { status: 'fail', detail: '플레이어 API 없음' });
      return;
    }
    let target: number;
    try {
      target = clampSeek(player.currentTimeMs(), deltaMs, player.durationMs());
      player.seekMs(target);
    } catch (e) {
      setCheck('seek', { status: 'fail', detail: `플레이어 API 오류: ${String(e)}` });
      return;
    }
    setTimeout(() => {
      let now: number | undefined;
      try { now = getPlayer()?.currentTimeMs(); } catch { now = undefined; }
      const ok = now !== undefined && Math.abs(now - target) < 1500;
      setCheck('seek', ok
        ? { status: 'ok', detail: `${Math.round(target / 1000)}초로 이동` }
        : { status: 'fail', detail: `목표 ${target}ms, 실제 ${now ?? '없음'}ms` });
    }, 1000);
  }

  let lastPath = '';

  function mount() {
    overlay = mountOverlay(document, {
      onSeek,
      onLearnLangChange(lang) {
        learnLang = lang;
        if (!session.hasCues(lang)) void loadLang(lang, episode);
      },
      onCopyReport() {
        const text = report();
        if (window.LinguaFlixAndroid) window.LinguaFlixAndroid.copy(text);
        else void navigator.clipboard?.writeText(text);
      },
    });
    overlay.setReport(report());
    if (session.tracks.length) overlay.setLanguages(availableLearningLanguages(session.tracks), learnLang);

    setInterval(() => {
      const video = document.querySelector('video');
      if (video && !video.paused && video.currentTime > 0 && checks.playback.status !== 'ok') {
        setCheck('playback', { status: 'ok' });
      }
      syncActiveManifest();
      if (location.pathname !== lastPath) { lastPath = location.pathname; overlay?.setReport(report()); }
      let timeMs = video ? video.currentTime * 1000 : 0;
      try { timeMs = getPlayer()?.currentTimeMs() ?? timeMs; } catch { /* fall back to <video> time */ }
      const missing = session.tracks.length > 0 && (!learnLang || !pickTrack(session.tracks, learnLang));
      const lines = learnLang ? session.linesAt(timeMs, learnLang) : { learn: null, ko: session.linesAt(timeMs, 'ko').ko };
      overlay?.showLines(video ? lines.learn : null, video ? lines.ko : null, Boolean(video) && missing);
    }, TICK_MS);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', mount, { once: true });
  else mount();
}

start();
