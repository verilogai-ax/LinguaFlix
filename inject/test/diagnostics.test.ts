import { buildReport, type CheckId, type CheckState } from '../src/diagnostics';

const ok: CheckState = { status: 'ok' };

test('report shows each check in Korean, including failure detail', () => {
  const r = buildReport({ page: ok, playback: ok, manifest: ok, subtitleFetch: ok,
    seek: { status: 'fail', detail: '플레이어 API 없음' } }, { userAgent: 'UA', appVersion: '0.0.1' });
  expect(r).toContain('이동: 실패 (플레이어 API 없음)');
  expect(r).toContain('재생: 성공');
  expect(r).toContain('넷플릭스 페이지: 성공');
  expect(r).toContain('UA');
  expect(r).toContain('0.0.1');
});
test('pending checks show 대기 with detail', () => {
  const checks: Record<CheckId, CheckState> = { page: ok, playback: { status: 'pending' }, manifest: { status: 'pending' },
    subtitleFetch: { status: 'ok', detail: 'en 812줄, ko 790줄' }, seek: { status: 'pending' } };
  const r = buildReport(checks, { userAgent: 'UA', appVersion: '0.0.1' });
  expect(r).toContain('자막 목록: 대기');
  expect(r).toContain('자막 받기: 성공 (en 812줄, ko 790줄)');
});
