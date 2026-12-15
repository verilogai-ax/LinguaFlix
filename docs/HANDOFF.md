# LinguaFlix 작업 인수인계 (2026-12-15, v0.3.5)

새 대화에서 이어 할 때 이 문서와 README.md를 먼저 읽으세요. 사용자와는 한국어로 대화합니다.

## 현재 상태
- 앱: `overlay/` (Kotlin, minSdk 30, arm64 전용). 최신 0.3.9 (versionCode 17). main = phase1.1-overlay (작업 브랜치).
- GitHub: https://github.com/verilogai-ax/LinguaFlix — push 가능. **Release 생성은 세션에서 막힘(403)** → APK·설명 글은 준비해 주고 사용자가 직접 릴리스. README 링크는 releases/latest.
- 빌드: `cd overlay && ./gradlew testDebugUnitTest assembleDebug lintDebug --no-daemon -q` (JDK 21, SDK ~/android-sdk, local.properties 필요). 실패 확인: `grep -l "<failure" app/build/test-results/testDebugUnitTest/*.xml`, lint 오류 0 유지.
- 테스트 122개 (반복 시뮬레이션 PlaybackSimulationTest 포함). Robolectric은 Maven 429로 못 씀. 에뮬레이터 없음(/dev/kvm 없음).
- 서명: `overlay/keystore/debug.jks` (password android) — 덮어 설치를 위해 유지.
- 커밋 트레일러: Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com> / Claude-Session 줄.

## 핵심 설계
- 넷플릭스 위치·이동: NotificationListener + MediaSession(`netflix/NetflixSession`). 넷플릭스 자막 글자는 읽을 수 없음(확인됨).
- 반복: `playback/RepeatController` — Sentence/Replay/Ab. 방금 끝난 문장 규칙(1.5s, 앞 문장과 간격 ≤3s). 넷플릭스가 seek를 최대 6s 앞에 도착시키는 것을 허용(approachFrom). 모든 종료는 `release()` → `onFinished`로 횟수 누적.
- 5번 반복 문장: `notes/StudyNotes`(누적, 원본 cue 시간 키), `DocxWriter`, 파일 files/study_notes.tsv. 합계 ≥5만 내보내기.
- 넷플릭스 화면 여부: `netflix/ForegroundTracker` (넷플릭스의 마지막 RESUMED/PAUSED, STOPPED 무시, 기기 종료/시작 초기화), UsageStats 0.5s 폴링 + 3s 겹침.
- 자막 파일: `subtitle/SubtitleFile` (ZIP/GZ, SMI, HTML·ASS 감지, 이유 메시지), 줄 단위 SRT/VTT 파서, BOM 없는 UTF-16.
- 자막 넣기: SubtitlePickerActivity(검색·다운로드 폴더에서 열리는 파일 선택), ShareSubtitleActivity(공유/열기 → Settings.lastTitle 작품에 넣기).
- 화면: 버튼 줄(StudyDock)은 오른쪽 가장자리 세로 기둥(0.3.8~), 자막은 아래 가운데. 자막 크기 Settings.subtitleSizeSp(기본 22sp), SyncPanel에서 ±2: 이전 문장·5초 뒤로·반복(×5)·5초 앞으로·다음 문장 | A–B·한·⋯.

## 진행 중 / 다음
- 사용자 확인 대기: v0.3.5에서 다운로드한 .srt가 들어가는지(이전 실패 원인 추정: 파일 이름이 msf:… 로 와서 이름 검사에 걸림 — 0.3.5에서 이름 검사 제거). 보내온 파일 두 개(독일어, 페르시아어)는 정상 SRT였음 → 영어 자막을 받도록 안내함.
- 남겨 둔 개선: 문서 시간은 자막 파일 기준(싱크 미반영), 반투명 화면에서 잠깐 숨음, 노트 파일 메인 스레드 I/O, 탭 0.3s 이전 무반응.
- 사용자 선호: 한국어, 짧고 쉬운 설명, 기능 요청 즉시 반영 후 APK 전달, 미리보기 이미지 좋아함.
- 주의: 안드로이드 정규식(ICU)은 짝 없는 `}`를 거부함(PC 자바는 허용) → AndroidRegexTest가 막음. 의심되면 PyICU로 검사.
- 0.3.7: VIDEO_APPS = 넷플릭스+유튜브. ForegroundTracker(Set), NetflixSession.preferred = 앞에 있는 앱. 사용 정보 권한 없으면 영상 앱 세션이 있을 때만 표시.
