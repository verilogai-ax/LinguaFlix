import type { Cue } from './types';

const DEFAULT_TICK_RATE = 10_000_000;

function parseTime(value: string | null, tickRate: number): number | null {
  if (!value) return null;
  const v = value.trim();
  const ticks = /^(\d+(?:\.\d+)?)t$/.exec(v);
  if (ticks) return Math.round((parseFloat(ticks[1]) / tickRate) * 1000);
  const clock = /^(\d+):(\d{2}):(\d{2}(?:\.\d+)?)$/.exec(v);
  if (clock) {
    const [, h, m, s] = clock;
    return Math.round((+h * 3600 + +m * 60 + parseFloat(s)) * 1000);
  }
  const offset = /^(\d+(?:\.\d+)?)(h|m|s|ms)$/.exec(v);
  if (offset) {
    const n = parseFloat(offset[1]);
    const mult = { h: 3_600_000, m: 60_000, s: 1000, ms: 1 }[offset[2] as 'h' | 'm' | 's' | 'ms'];
    return Math.round(n * mult);
  }
  return null;
}

function isRubyText(el: Element): boolean {
  if (el.localName === 'rt' || el.localName === 'rp') return true;
  for (const attr of Array.from(el.attributes)) {
    if (attr.localName === 'ruby' && attr.value === 'text') return true;
  }
  return false;
}

function textOf(node: Node): string {
  if (node.nodeType === 3) return node.nodeValue ?? '';
  if (node.nodeType !== 1) return '';
  const el = node as Element;
  if (el.localName === 'br') return '\n';
  if (isRubyText(el)) return '';
  return Array.from(el.childNodes).map(textOf).join('');
}

function cleanText(raw: string): string {
  return raw
    .split('\n')
    .map(line => line.replace(/\s+/g, ' ').trim())
    .filter(line => line.length > 0)
    .join('\n');
}

export function parseTtml(xml: string): Cue[] {
  const doc = new DOMParser().parseFromString(xml, 'application/xml');
  const root = doc.documentElement;
  let tickRate = DEFAULT_TICK_RATE;
  for (const attr of Array.from(root.attributes)) {
    if (attr.localName === 'tickRate') tickRate = Number(attr.value) || DEFAULT_TICK_RATE;
  }
  const cues: Cue[] = [];
  for (const p of Array.from(doc.getElementsByTagNameNS('*', 'p'))) {
    const startMs = parseTime(p.getAttribute('begin'), tickRate);
    const endMs = parseTime(p.getAttribute('end'), tickRate);
    if (startMs === null || endMs === null) continue;
    const text = cleanText(textOf(p));
    if (!text) continue;
    cues.push({ startMs, endMs, text });
  }
  return cues.sort((a, b) => a.startMs - b.startMs);
}
