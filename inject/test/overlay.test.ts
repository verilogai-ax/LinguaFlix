import { mountOverlay } from '../src/ui/overlay';

const makeHandlers = () => ({ onSeek: vi.fn(), onLearnLangChange: vi.fn(), onCopyReport: vi.fn() });
const click = (sel: string) => (document.querySelector(sel) as HTMLElement).click();

beforeEach(() => { document.body.innerHTML = ''; });

test('overlay shows both lines and missing-language message', () => {
  const api = mountOverlay(document, makeHandlers());
  api.showLines('Hi', '안녕', false);
  expect(document.body.textContent).toContain('Hi');
  expect(document.body.textContent).toContain('안녕');
  api.showLines(null, '안녕', true);
  expect(document.body.textContent).toContain('이 작품에는 해당 자막이 없어요');
});
test('seek buttons call onSeek with ±5000', () => {
  const handlers = makeHandlers();
  mountOverlay(document, handlers);
  click('[data-action="back5"]');
  click('[data-action="fwd5"]');
  expect(handlers.onSeek.mock.calls).toEqual([[-5000], [5000]]);
});
test('language select lists only available languages and reports change', () => {
  const handlers = makeHandlers();
  const api = mountOverlay(document, handlers);
  api.setLanguages(['en', 'zh'], 'en');
  const select = document.querySelector('[data-role="learn-lang"]') as HTMLSelectElement;
  expect(Array.from(select.options).map(o => o.value)).toEqual(['en', 'zh']);
  select.value = 'zh';
  select.dispatchEvent(new Event('change'));
  expect(handlers.onLearnLangChange).toHaveBeenCalledWith('zh');
});
test('report panel shows text and copy button calls handler', () => {
  const handlers = makeHandlers();
  const api = mountOverlay(document, handlers);
  api.setReport('재생: 성공');
  expect(document.body.textContent).toContain('재생: 성공');
  click('[data-action="copy-report"]');
  expect(handlers.onCopyReport).toHaveBeenCalled();
});
