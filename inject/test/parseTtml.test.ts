import { parseTtml } from '../src/subtitles/parseTtml';
import { read } from './helpers';

const clockXml = `<tt xmlns="http://www.w3.org/ns/ttml"><body><div>
  <p begin="00:00:01.500" end="00:00:03.000">Hello</p></div></body></tt>`;
const unsortedWithEmptyXml = `<tt xmlns="http://www.w3.org/ns/ttml"><body><div>
  <p begin="00:00:03.000" end="00:00:04.000">B</p>
  <p begin="00:00:02.000" end="00:00:02.500">  </p>
  <p begin="00:00:01.000" end="00:00:02.000">A</p></div></body></tt>`;

test('parses tick-based TTML (ttp:tickRate)', () => {
  const cues = parseTtml(read('en-basic.ttml'));
  expect(cues[0]).toEqual({ startMs: 1000, endMs: 2500, text: "I'm sorry." });
});
test('parses clock-time TTML (00:00:01.500)', () => {
  expect(parseTtml(clockXml)[0].startMs).toBe(1500);
});
test('keeps <br/> as newline and flattens nested span', () => {
  expect(parseTtml(read('en-basic.ttml'))[1].text).toBe("Wait!\nDon't go.");
});
test('drops ruby readings, keeps base text', () => {
  expect(parseTtml(read('ja-ruby.ttml'))[0].text).toBe('漢字を読む');
});
test('sorts by start and skips empty cues', () => {
  const cues = parseTtml(unsortedWithEmptyXml);
  expect(cues.map(c => c.startMs)).toEqual([1000, 3000]);
});
