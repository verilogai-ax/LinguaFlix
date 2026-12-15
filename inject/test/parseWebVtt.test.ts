import { parseWebVtt } from '../src/subtitles/parseWebVtt';

test('parses cues with settings and strips tags', () => {
  const vtt = "WEBVTT\n\n1\n00:00:01.000 --> 00:00:02.500 position:50%\n<c.bg>I'm <i>sorry</i>.</c>\n";
  expect(parseWebVtt(vtt)).toEqual([{ startMs: 1000, endMs: 2500, text: "I'm sorry." }]);
});
test('accepts mm:ss.mmm and multi-line text', () => {
  expect(parseWebVtt('WEBVTT\n\n00:03.000 --> 00:04.000\nA\nB\n')[0]).toEqual({ startMs: 3000, endMs: 4000, text: 'A\nB' });
});
test('handles CRLF line endings and decodes entities', () => {
  expect(parseWebVtt('WEBVTT\r\n\r\n00:00:01.000 --> 00:00:02.000\r\nTom &amp; Jerry\r\n')[0].text).toBe('Tom & Jerry');
});
