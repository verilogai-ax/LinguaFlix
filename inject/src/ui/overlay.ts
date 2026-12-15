import type { LearningLanguage } from '../netflix/tracks';

export interface OverlayHandlers {
  onSeek(deltaMs: number): void;
  onLearnLangChange(lang: LearningLanguage): void;
  onCopyReport(): void;
}

export interface OverlayApi {
  showLines(learn: string | null, ko: string | null, missingLearn: boolean): void;
  setLanguages(langs: LearningLanguage[], selected: string | null): void;
  setReport(text: string): void;
}

export const SEEK_STEP_MS = 5000;
const MISSING_TEXT = '이 작품에는 해당 자막이 없어요';
const LANG_NAMES: Record<LearningLanguage, string> = { en: '영어', ja: '일본어', zh: '중국어' };

const CSS = `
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

function el<K extends keyof HTMLElementTagNameMap>(doc: Document, tag: K, attrs: Record<string, string> = {}, text = '') {
  const node = doc.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) node.setAttribute(k, v);
  if (text) node.textContent = text;
  return node;
}

export function mountOverlay(doc: Document, handlers: OverlayHandlers): OverlayApi {
  const style = el(doc, 'style', {}, CSS);
  const root = el(doc, 'div', { id: 'lf-root' });

  const subs = el(doc, 'div', { id: 'lf-subs' });
  const learnLine = el(doc, 'div', { id: 'lf-learn' });
  const koLine = el(doc, 'div', { id: 'lf-ko' });
  subs.append(learnLine, el(doc, 'br'), koLine);

  const bar = el(doc, 'div', { id: 'lf-bar' });
  const back = el(doc, 'button', { 'data-action': 'back5', type: 'button' }, '⏪ 5초');
  const fwd = el(doc, 'button', { 'data-action': 'fwd5', type: 'button' }, '5초 ⏩');
  const select = el(doc, 'select', { 'data-role': 'learn-lang' });
  back.addEventListener('click', () => handlers.onSeek(-SEEK_STEP_MS));
  fwd.addEventListener('click', () => handlers.onSeek(SEEK_STEP_MS));
  select.addEventListener('change', () => handlers.onLearnLangChange(select.value as LearningLanguage));
  bar.append(back, select, fwd);

  const diag = el(doc, 'div', { id: 'lf-diag', 'data-collapsed': 'false' });
  const toggle = el(doc, 'button', { 'data-action': 'toggle-diag', type: 'button' }, '진단');
  const report = el(doc, 'pre');
  const copy = el(doc, 'button', { 'data-action': 'copy-report', type: 'button' }, '결과 복사');
  toggle.addEventListener('click', () =>
    diag.setAttribute('data-collapsed', diag.getAttribute('data-collapsed') === 'true' ? 'false' : 'true'));
  copy.addEventListener('click', () => handlers.onCopyReport());
  diag.append(toggle, report, copy);

  root.append(subs, bar, diag);
  const attach = () => {
    const host = (doc.fullscreenElement as HTMLElement | null) ?? doc.body ?? doc.documentElement;
    if (root.parentNode !== host) host.appendChild(root);
    if (!style.isConnected) (doc.head ?? doc.documentElement).appendChild(style);
  };
  attach();
  doc.addEventListener('fullscreenchange', attach);

  const setLine = (node: HTMLElement, text: string | null) => {
    node.textContent = text ?? '';
    node.style.display = text ? '' : 'none';
  };

  return {
    showLines(learn, ko, missingLearn) {
      setLine(learnLine, missingLearn ? MISSING_TEXT : learn);
      setLine(koLine, ko);
    },
    setLanguages(langs, selected) {
      select.replaceChildren(...langs.map(l => el(doc, 'option', { value: l }, LANG_NAMES[l])));
      select.style.display = langs.length ? '' : 'none';
      if (selected) select.value = selected;
    },
    setReport(text) {
      report.textContent = text;
    },
  };
}
