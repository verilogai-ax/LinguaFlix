export type CheckId = 'page' | 'playback' | 'manifest' | 'subtitleFetch' | 'seek';
export type CheckState = { status: 'pending' | 'ok' | 'fail'; detail?: string };

export const CHECK_ORDER: CheckId[] = ['page', 'playback', 'manifest', 'subtitleFetch', 'seek'];

export const CHECK_NAMES: Record<CheckId, string> = {
  page: '넷플릭스 페이지',
  playback: '재생',
  manifest: '자막 목록',
  subtitleFetch: '자막 받기',
  seek: '이동',
};

const STATUS_NAMES: Record<CheckState['status'], string> = { pending: '대기', ok: '성공', fail: '실패' };

export function checkLine(id: CheckId, state: CheckState): string {
  const detail = state.detail ? ` (${state.detail})` : '';
  return `${CHECK_NAMES[id]}: ${STATUS_NAMES[state.status]}${detail}`;
}

export function buildReport(
  checks: Record<CheckId, CheckState>,
  env: { userAgent: string; appVersion: string; url?: string; platform?: string; errors?: string[] },
): string {
  const lines = [`LinguaFlix 0단계 진단 (앱 ${env.appVersion})`, ...CHECK_ORDER.map(id => checkLine(id, checks[id]))];
  if (env.url !== undefined) lines.push(`주소: ${env.url}`);
  if (env.platform !== undefined) lines.push(`플랫폼: ${env.platform}`);
  if (env.errors !== undefined) lines.push(`페이지 오류: ${env.errors.length ? env.errors.join(' | ') : '없음'}`);
  lines.push(`브라우저: ${env.userAgent}`);
  return lines.join('\n');
}
