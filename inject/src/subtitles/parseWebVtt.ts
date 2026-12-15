import type { Cue } from './types';

const TIMING = /^((?:\d+:)?\d{2}:\d{2}\.\d{3})\s+-->\s+((?:\d+:)?\d{2}:\d{2}\.\d{3})/;

function toMs(stamp: string): number {
  const parts = stamp.split(':');
  const secs = parseFloat(parts.pop()!);
  const mins = parseInt(parts.pop() ?? '0', 10);
  const hours = parseInt(parts.pop() ?? '0', 10);
  return Math.round((hours * 3600 + mins * 60 + secs) * 1000);
}

function decode(text: string): string {
  return text
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&nbsp;/g, ' ')
    .replace(/&lrm;|&rlm;/g, '')
    .replace(/&amp;/g, '&');
}

export function parseWebVtt(text: string): Cue[] {
  const blocks = text.replace(/\r\n?/g, '\n').split(/\n{2,}/);
  const cues: Cue[] = [];
  for (const block of blocks) {
    const lines = block.split('\n');
    const i = lines.findIndex(l => TIMING.test(l));
    if (i < 0) continue;
    const m = TIMING.exec(lines[i])!;
    const body = lines
      .slice(i + 1)
      .map(l => decode(l.replace(/<[^>]*>/g, '')).trim())
      .filter(l => l.length > 0)
      .join('\n');
    if (!body) continue;
    cues.push({ startMs: toMs(m[1]), endMs: toMs(m[2]), text: body });
  }
  return cues.sort((a, b) => a.startMs - b.startMs);
}
