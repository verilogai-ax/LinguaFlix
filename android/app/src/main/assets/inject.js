"use strict";
(() => {
  // src/netflix/tracks.ts
  var FORMAT_KEYS = {
    "webvtt-lssdh-ios8": "webvtt",
    "dfxp-ls-sdh": "ttml",
    "imsc1.1": "ttml",
    simplesdh: "ttml"
  };
  var ZH_ORDER = ["zh-Hans", "zh-Hant", "zh"];
  var isObj = (v) => typeof v === "object" && v !== null && !Array.isArray(v);
  function firstUrl(downloadable) {
    if (!isObj(downloadable)) return void 0;
    const byCdn = downloadable.downloadUrls;
    if (isObj(byCdn)) {
      const first = Object.values(byCdn).find((v) => typeof v === "string");
      if (typeof first === "string") return first;
    }
    const legacy = downloadable.urls;
    if (Array.isArray(legacy) && isObj(legacy[0]) && typeof legacy[0].url === "string") return legacy[0].url;
    return void 0;
  }
  function extractTracks(manifest) {
    if (!isObj(manifest)) return null;
    const holder = isObj(manifest.result) ? manifest.result : manifest;
    const raw = holder.timedtexttracks;
    if (!Array.isArray(raw)) return null;
    const tracks = [];
    for (const t of raw) {
      if (!isObj(t) || t.isNoneTrack || typeof t.language !== "string") continue;
      const urls = {};
      if (isObj(t.ttDownloadables)) {
        for (const [key, value] of Object.entries(t.ttDownloadables)) {
          const format = FORMAT_KEYS[key];
          const url = firstUrl(value);
          if (format && url && !urls[format]) urls[format] = url;
        }
      }
      tracks.push({
        language: t.language,
        label: typeof t.languageDescription === "string" ? t.languageDescription : t.language,
        forced: Boolean(t.isForcedNarrative),
        urls
      });
    }
    return tracks;
  }
  function pickTrack(tracks, lang) {
    const candidates = lang === "zh" ? ZH_ORDER : [lang];
    for (const code of candidates) {
      const matches = tracks.filter((t) => t.language === code);
      const best = matches.find((t) => !t.forced) ?? matches[0];
      if (best) return best;
    }
    return null;
  }
  function pickFormat(track) {
    if (track.urls.webvtt) return { format: "webvtt", url: track.urls.webvtt };
    if (track.urls.ttml) return { format: "ttml", url: track.urls.ttml };
    return null;
  }
  function availableLearningLanguages(tracks) {
    return ["en", "ja", "zh"].filter((lang) => {
      const track = pickTrack(tracks, lang);
      return track !== null && pickFormat(track) !== null;
    });
  }
  function extractMovieId(manifest) {
    if (!isObj(manifest)) return null;
    const holder = isObj(manifest.result) ? manifest.result : manifest;
    const id = Number(holder.movieId);
    return Number.isFinite(id) && id > 0 ? id : null;
  }

  // src/netflix/manifestHook.ts
  function installManifestHook(onTracks, json = JSON) {
    const original = json.parse.bind(json);
    json.parse = function patchedParse(text, reviver) {
      const result = original(text, reviver);
      try {
        const tracks = extractTracks(result);
        if (tracks && tracks.length > 0) onTracks(tracks, result);
      } catch {
      }
      return result;
    };
  }

  // src/netflix/player.ts
  function clampSeek(currentMs, deltaMs, durationMs) {
    const target = Math.max(currentMs + deltaMs, 0);
    return Number.isFinite(durationMs) && durationMs > 0 ? Math.min(target, durationMs) : target;
  }
  function getPlayer(win = window) {
    try {
      const videoPlayer = win.netflix?.appContext?.state?.playerApp?.getAPI?.()?.videoPlayer;
      if (!videoPlayer) return null;
      const ids = videoPlayer.getAllPlayerSessionIds?.() ?? [];
      if (ids.length === 0) return null;
      const p = videoPlayer.getVideoPlayerBySessionId(ids[ids.length - 1]);
      if (!p || typeof p.getCurrentTime !== "function" || typeof p.getDuration !== "function" || typeof p.seek !== "function") {
        return null;
      }
      if (!Number.isFinite(p.getCurrentTime())) return null;
      return {
        currentTimeMs: () => p.getCurrentTime(),
        durationMs: () => p.getDuration(),
        seekMs: (ms) => p.seek(ms)
      };
    } catch {
      return null;
    }
  }

  // src/netflix/watchId.ts
  function watchIdFromPath(path) {
    const m = /\/watch\/(\d+)/.exec(path);
    return m ? Number(m[1]) : null;
  }
  function activeManifest(store, path, activeId) {
    const id = watchIdFromPath(path);
    if (id === null || id === activeId) return null;
    const tracks = store.get(id);
    return tracks ? { id, tracks } : null;
  }

  // src/subtitles/parseTtml.ts
  var DEFAULT_TICK_RATE = 1e7;
  function parseTime(value, tickRate) {
    if (!value) return null;
    const v = value.trim();
    const ticks = /^(\d+(?:\.\d+)?)t$/.exec(v);
    if (ticks) return Math.round(parseFloat(ticks[1]) / tickRate * 1e3);
    const clock = /^(\d+):(\d{2}):(\d{2}(?:\.\d+)?)$/.exec(v);
    if (clock) {
      const [, h, m, s] = clock;
      return Math.round((+h * 3600 + +m * 60 + parseFloat(s)) * 1e3);
    }
    const offset = /^(\d+(?:\.\d+)?)(h|m|s|ms)$/.exec(v);
    if (offset) {
      const n = parseFloat(offset[1]);
      const mult = { h: 36e5, m: 6e4, s: 1e3, ms: 1 }[offset[2]];
      return Math.round(n * mult);
    }
    return null;
  }
  function isRubyText(el2) {
    if (el2.localName === "rt" || el2.localName === "rp") return true;
    for (const attr of Array.from(el2.attributes)) {
      if (attr.localName === "ruby" && attr.value === "text") return true;
    }
    return false;
  }
  function textOf(node) {
    if (node.nodeType === 3) return node.nodeValue ?? "";
    if (node.nodeType !== 1) return "";
    const el2 = node;
    if (el2.localName === "br") return "\n";
    if (isRubyText(el2)) return "";
    return Array.from(el2.childNodes).map(textOf).join("");
  }
  function cleanText(raw) {
    return raw.split("\n").map((line) => line.replace(/\s+/g, " ").trim()).filter((line) => line.length > 0).join("\n");
  }
  function parseTtml(xml) {
    const doc = new DOMParser().parseFromString(xml, "application/xml");
    const root = doc.documentElement;
    let tickRate = DEFAULT_TICK_RATE;
    for (const attr of Array.from(root.attributes)) {
      if (attr.localName === "tickRate") tickRate = Number(attr.value) || DEFAULT_TICK_RATE;
    }
    const cues = [];
    for (const p of Array.from(doc.getElementsByTagNameNS("*", "p"))) {
      const startMs = parseTime(p.getAttribute("begin"), tickRate);
      const endMs = parseTime(p.getAttribute("end"), tickRate);
      if (startMs === null || endMs === null) continue;
      const text = cleanText(textOf(p));
      if (!text) continue;
      cues.push({ startMs, endMs, text });
    }
    return cues.sort((a, b) => a.startMs - b.startMs);
  }

  // src/subtitles/parseWebVtt.ts
  var TIMING = /^((?:\d+:)?\d{2}:\d{2}\.\d{3})\s+-->\s+((?:\d+:)?\d{2}:\d{2}\.\d{3})/;
  function toMs(stamp) {
    const parts = stamp.split(":");
    const secs = parseFloat(parts.pop());
    const mins = parseInt(parts.pop() ?? "0", 10);
    const hours = parseInt(parts.pop() ?? "0", 10);
    return Math.round((hours * 3600 + mins * 60 + secs) * 1e3);
  }
  function decode(text) {
    return text.replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&nbsp;/g, " ").replace(/&lrm;|&rlm;/g, "").replace(/&amp;/g, "&");
  }
  function parseWebVtt(text) {
    const blocks = text.replace(/\r\n?/g, "\n").split(/\n{2,}/);
    const cues = [];
    for (const block of blocks) {
      const lines = block.split("\n");
      const i = lines.findIndex((l) => TIMING.test(l));
      if (i < 0) continue;
      const m = TIMING.exec(lines[i]);
      const body = lines.slice(i + 1).map((l) => decode(l.replace(/<[^>]*>/g, "")).trim()).filter((l) => l.length > 0).join("\n");
      if (!body) continue;
      cues.push({ startMs: toMs(m[1]), endMs: toMs(m[2]), text: body });
    }
    return cues.sort((a, b) => a.startMs - b.startMs);
  }

  // src/subtitles/cueIndexAt.ts
  function cueIndexAt(cues, timeMs) {
    let lo = 0;
    let hi = cues.length - 1;
    let last = -1;
    while (lo <= hi) {
      const mid = lo + hi >> 1;
      if (cues[mid].startMs <= timeMs) {
        last = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return last >= 0 && timeMs < cues[last].endMs ? last : -1;
  }

  // src/session.ts
  var SubtitleSession = class {
    constructor() {
      this.tracks = [];
      this.cues = /* @__PURE__ */ new Map();
    }
    reset(tracks) {
      this.tracks = tracks;
      this.cues.clear();
    }
    setCues(lang, cues) {
      this.cues.set(lang, cues);
    }
    hasCues(lang) {
      return (this.cues.get(lang)?.length ?? 0) > 0;
    }
    linesAt(timeMs, learnLang) {
      return { learn: this.lineAt(learnLang, timeMs), ko: this.lineAt("ko", timeMs) };
    }
    lineAt(lang, timeMs) {
      const cues = this.cues.get(lang);
      if (!cues) return null;
      const i = cueIndexAt(cues, timeMs);
      return i < 0 ? null : cues[i].text;
    }
  };

  // src/ui/overlay.ts
  var SEEK_STEP_MS = 5e3;
  var MISSING_TEXT = "\uC774 \uC791\uD488\uC5D0\uB294 \uD574\uB2F9 \uC790\uB9C9\uC774 \uC5C6\uC5B4\uC694";
  var LANG_NAMES = { en: "\uC601\uC5B4", ja: "\uC77C\uBCF8\uC5B4", zh: "\uC911\uAD6D\uC5B4" };
  var CSS = `
#lf-root{position:fixed;inset:0;pointer-events:none;z-index:2147483647;font-family:sans-serif}
#lf-subs{position:absolute;left:5%;right:5%;bottom:84px;text-align:center}
#lf-subs div{display:inline-block;max-width:100%;white-space:pre-line;background:rgba(0,0,0,.65);color:#fff;
  padding:2px 10px;border-radius:6px;margin:2px 0}
#lf-learn{font-size:26px}#lf-ko{font-size:20px;color:#ffe08a!important}
#lf-bar{position:absolute;left:50%;bottom:16px;transform:translateX(-50%);display:flex;gap:8px;pointer-events:auto}
#lf-bar button,#lf-bar select{font-size:18px;padding:8px 14px;border-radius:20px;border:0;background:rgba(30,30,30,.85);color:#fff}
#lf-diag{position:absolute;top:12px;right:12px;max-width:60%;pointer-events:auto;background:rgba(0,0,0,.8);color:#fff;
  font-size:13px;border-radius:8px;padding:6px 10px}
#lf-diag pre{white-space:pre-wrap;margin:6px 0}
#lf-diag[data-collapsed="true"] pre,#lf-diag[data-collapsed="true"] [data-action="copy-report"]{display:none}
`;
  function el(doc, tag, attrs = {}, text = "") {
    const node = doc.createElement(tag);
    for (const [k, v] of Object.entries(attrs)) node.setAttribute(k, v);
    if (text) node.textContent = text;
    return node;
  }
  function mountOverlay(doc, handlers) {
    const style = el(doc, "style", {}, CSS);
    const root = el(doc, "div", { id: "lf-root" });
    const subs = el(doc, "div", { id: "lf-subs" });
    const learnLine = el(doc, "div", { id: "lf-learn" });
    const koLine = el(doc, "div", { id: "lf-ko" });
    subs.append(learnLine, el(doc, "br"), koLine);
    const bar = el(doc, "div", { id: "lf-bar" });
    const back = el(doc, "button", { "data-action": "back5", type: "button" }, "\u23EA 5\uCD08");
    const fwd = el(doc, "button", { "data-action": "fwd5", type: "button" }, "5\uCD08 \u23E9");
    const select = el(doc, "select", { "data-role": "learn-lang" });
    back.addEventListener("click", () => handlers.onSeek(-SEEK_STEP_MS));
    fwd.addEventListener("click", () => handlers.onSeek(SEEK_STEP_MS));
    select.addEventListener("change", () => handlers.onLearnLangChange(select.value));
    bar.append(back, select, fwd);
    const diag = el(doc, "div", { id: "lf-diag", "data-collapsed": "false" });
    const toggle = el(doc, "button", { "data-action": "toggle-diag", type: "button" }, "\uC9C4\uB2E8");
    const report = el(doc, "pre");
    const copy = el(doc, "button", { "data-action": "copy-report", type: "button" }, "\uACB0\uACFC \uBCF5\uC0AC");
    toggle.addEventListener("click", () => diag.setAttribute("data-collapsed", diag.getAttribute("data-collapsed") === "true" ? "false" : "true"));
    copy.addEventListener("click", () => handlers.onCopyReport());
    diag.append(toggle, report, copy);
    root.append(subs, bar, diag);
    const attach = () => {
      const host = doc.fullscreenElement ?? doc.body ?? doc.documentElement;
      if (root.parentNode !== host) host.appendChild(root);
      if (!style.isConnected) (doc.head ?? doc.documentElement).appendChild(style);
    };
    attach();
    doc.addEventListener("fullscreenchange", attach);
    const setLine = (node, text) => {
      node.textContent = text ?? "";
      node.style.display = text ? "" : "none";
    };
    return {
      showLines(learn, ko, missingLearn) {
        setLine(learnLine, missingLearn ? MISSING_TEXT : learn);
        setLine(koLine, ko);
      },
      setLanguages(langs, selected) {
        select.replaceChildren(...langs.map((l) => el(doc, "option", { value: l }, LANG_NAMES[l])));
        select.style.display = langs.length ? "" : "none";
        if (selected) select.value = selected;
      },
      setReport(text) {
        report.textContent = text;
      }
    };
  }

  // src/diagnostics.ts
  var CHECK_ORDER = ["page", "playback", "manifest", "subtitleFetch", "seek"];
  var CHECK_NAMES = {
    page: "\uB137\uD50C\uB9AD\uC2A4 \uD398\uC774\uC9C0",
    playback: "\uC7AC\uC0DD",
    manifest: "\uC790\uB9C9 \uBAA9\uB85D",
    subtitleFetch: "\uC790\uB9C9 \uBC1B\uAE30",
    seek: "\uC774\uB3D9"
  };
  var STATUS_NAMES = { pending: "\uB300\uAE30", ok: "\uC131\uACF5", fail: "\uC2E4\uD328" };
  function checkLine(id, state) {
    const detail = state.detail ? ` (${state.detail})` : "";
    return `${CHECK_NAMES[id]}: ${STATUS_NAMES[state.status]}${detail}`;
  }
  function buildReport(checks, env) {
    const lines = [`LinguaFlix 0\uB2E8\uACC4 \uC9C4\uB2E8 (\uC571 ${env.appVersion})`, ...CHECK_ORDER.map((id) => checkLine(id, checks[id]))];
    if (env.url !== void 0) lines.push(`\uC8FC\uC18C: ${env.url}`);
    if (env.platform !== void 0) lines.push(`\uD50C\uB7AB\uD3FC: ${env.platform}`);
    if (env.errors !== void 0) lines.push(`\uD398\uC774\uC9C0 \uC624\uB958: ${env.errors.length ? env.errors.join(" | ") : "\uC5C6\uC74C"}`);
    lines.push(`\uBE0C\uB77C\uC6B0\uC800: ${env.userAgent}`);
    return lines.join("\n");
  }

  // src/main.ts
  var APP_VERSION = "0.0.3";
  var TICK_MS = 250;
  function start() {
    if (window.__linguaflixLoaded) return;
    window.__linguaflixLoaded = true;
    const session = new SubtitleSession();
    const checks = {
      page: { status: "ok" },
      playback: { status: "pending" },
      manifest: { status: "pending" },
      subtitleFetch: { status: "pending" },
      seek: { status: "pending", detail: "\u23EA/\u23E9 \uBC84\uD2BC\uC744 \uB20C\uB7EC \uBCF4\uC138\uC694" }
    };
    let overlay = null;
    let learnLang = null;
    let episode = 0;
    let activeId = null;
    const manifests = /* @__PURE__ */ new Map();
    const pageErrors = [];
    const recordError = (msg) => {
      if (pageErrors.length < 5) pageErrors.push(msg.slice(0, 160));
      overlay?.setReport(report());
    };
    window.addEventListener("error", (e) => recordError(e.message || String(e.error)));
    window.addEventListener("unhandledrejection", (e) => recordError(`Promise: ${String(e.reason)}`));
    const platformInfo = () => {
      const uad = navigator.userAgentData;
      return uad ? `${uad.platform} (mobile: ${uad.mobile})` : "\uC815\uBCF4 \uC5C6\uC74C";
    };
    const report = () => buildReport(checks, {
      userAgent: navigator.userAgent,
      appVersion: APP_VERSION,
      url: location.pathname,
      platform: platformInfo(),
      errors: pageErrors
    });
    const setCheck = (id, state) => {
      checks[id] = state;
      overlay?.setReport(report());
    };
    async function loadLang(lang, ep) {
      const track = pickTrack(session.tracks, lang);
      const source = track && pickFormat(track);
      if (!source) {
        setCheck("subtitleFetch", { status: "fail", detail: `${lang} \uC790\uB9C9 \uD30C\uC77C \uD615\uC2DD\uC744 \uC9C0\uC6D0\uD558\uC9C0 \uC54A\uC74C` });
        return;
      }
      try {
        const res = await fetch(source.url);
        const text = await res.text();
        if (ep !== episode) return;
        const cues = source.format === "webvtt" ? parseWebVtt(text) : parseTtml(text);
        session.setCues(lang, cues);
        const counts = [learnLang, "ko"].filter((l) => !!l && session.hasCues(l)).map((l) => `${l} \uB85C\uB4DC\uB428`);
        setCheck("subtitleFetch", cues.length > 0 ? { status: "ok", detail: `${counts.join(", ")} \xB7 ${lang} ${cues.length}\uC904 (${source.format})` } : { status: "fail", detail: `${lang} \uC790\uB9C9\uC774 \uBE44\uC5B4 \uC788\uC74C (${source.format})` });
      } catch (e) {
        setCheck("subtitleFetch", { status: "fail", detail: `${lang} \uBC1B\uAE30 \uC624\uB958: ${String(e)}` });
      }
    }
    function onTracks(tracks) {
      episode += 1;
      session.reset(tracks);
      const langs = availableLearningLanguages(tracks);
      if (!learnLang || !langs.includes(learnLang)) learnLang = langs[0] ?? null;
      setCheck("manifest", { status: "ok", detail: tracks.map((t) => t.language + (t.forced ? "(\uAC15\uC81C)" : "")).join(", ") });
      overlay?.setLanguages(langs, learnLang);
      if (learnLang) void loadLang(learnLang, episode);
      void loadLang("ko", episode);
    }
    installManifestHook((tracks, manifest) => {
      const id = extractMovieId(manifest);
      if (id !== null) manifests.set(id, tracks);
      syncActiveManifest();
      if (activeId === null) {
        setCheck("manifest", { status: "pending", detail: `\uBC1B\uC740 \uC791\uD488 ID ${[...manifests.keys()].join(",")} / \uD654\uBA74 ${location.pathname}` });
      }
    });
    function syncActiveManifest() {
      const next = activeManifest(manifests, location.pathname, activeId);
      if (!next) return;
      activeId = next.id;
      onTracks(next.tracks);
    }
    function onSeek(deltaMs) {
      const player = getPlayer();
      if (!player) {
        setCheck("seek", { status: "fail", detail: "\uD50C\uB808\uC774\uC5B4 API \uC5C6\uC74C" });
        return;
      }
      let target;
      try {
        target = clampSeek(player.currentTimeMs(), deltaMs, player.durationMs());
        player.seekMs(target);
      } catch (e) {
        setCheck("seek", { status: "fail", detail: `\uD50C\uB808\uC774\uC5B4 API \uC624\uB958: ${String(e)}` });
        return;
      }
      setTimeout(() => {
        let now;
        try {
          now = getPlayer()?.currentTimeMs();
        } catch {
          now = void 0;
        }
        const ok = now !== void 0 && Math.abs(now - target) < 1500;
        setCheck("seek", ok ? { status: "ok", detail: `${Math.round(target / 1e3)}\uCD08\uB85C \uC774\uB3D9` } : { status: "fail", detail: `\uBAA9\uD45C ${target}ms, \uC2E4\uC81C ${now ?? "\uC5C6\uC74C"}ms` });
      }, 1e3);
    }
    let lastPath = "";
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
        }
      });
      overlay.setReport(report());
      if (session.tracks.length) overlay.setLanguages(availableLearningLanguages(session.tracks), learnLang);
      setInterval(() => {
        const video = document.querySelector("video");
        if (video && !video.paused && video.currentTime > 0 && checks.playback.status !== "ok") {
          setCheck("playback", { status: "ok" });
        }
        syncActiveManifest();
        if (location.pathname !== lastPath) {
          lastPath = location.pathname;
          overlay?.setReport(report());
        }
        let timeMs = video ? video.currentTime * 1e3 : 0;
        try {
          timeMs = getPlayer()?.currentTimeMs() ?? timeMs;
        } catch {
        }
        const missing = session.tracks.length > 0 && (!learnLang || !pickTrack(session.tracks, learnLang));
        const lines = learnLang ? session.linesAt(timeMs, learnLang) : { learn: null, ko: session.linesAt(timeMs, "ko").ko };
        overlay?.showLines(video ? lines.learn : null, video ? lines.ko : null, Boolean(video) && missing);
      }, TICK_MS);
    }
    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", mount, { once: true });
    else mount();
  }
  start();
})();
