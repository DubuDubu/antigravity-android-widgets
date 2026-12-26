# Antigravity Android Dynamic Widget Engine

Claude Widgets (Dec 14 & Dec 23, 2026) 수준의 **대화형 Android 커스텀 위젯 생성·실행·렌더링 엔진** 레퍼런스 구현입니다.

## 주요 구성
- **2-파일 번들 (`manifest.json` + `widget.js`)**: `WidgetBundle`, `WidgetManifest`, `WidgetNode` AST
- **격리 JS 샌드박스**:
  - Android 프로덕션: `androidx.javascriptengine.JavaScriptSandbox` (WebView V8 프로세스 격리, 16MB 힙 상한, 20초 타임아웃)
  - JVM 테스트: `SandboxedRhinoJsEngine` (`ClassShutter { false }` + Instruction timeout observer) + V8 교차 검증(`scripts/verify_v8_sandbox.mjs`)
- **호스트 브릿지 & 보안 정책 (`WidgetPolicyEngine`, `WidgetHostBridge`)**:
  - 로컬 상태 `<= 64 KB`, 실행 시간 `<= 20초`, AI 호출 `<= 30회/일(기기)`, 텍스트 입력 `<= 500자`, 앱 7일 미실행 시 백그라운드 갱신 일시정지(`Update in Antigravity`)
  - 위젯당 최대 1개 커넥터, 금융/건강 커넥터 차단, HTTPS 도메인 화이트리스트, 명시적 사용자 승인(`Allow`), 버튼 최소 터치 타깃 `>= 32dp`
- **네이티브 Jetpack Glance 렌더러 (`DynamicGlanceAppWidget`)**:
  - Small / Medium / Large 반응형 레이아웃, Material You Dynamic Color, `LazyColumn` 스크롤 리스트, `CheckBox`, `TabBar`, `TextInputTrigger`(경량 바텀시트 + `ACTION_SEND`), `requestPinAppWidget()` 원클릭 배치, `WorkManager` 주기 갱신(15분 이상 + Battery Saver 감지)
- **내장 위젯 6종 (`WidgetTemplates.kt`)**:
  1. `meeting-prep` (Google Calendar + AI 요약 + Join 버튼)
  2. `launch-countdown` (카운트다운 + 로컬 체크박스 + 진행률)
  3. `store-orders` (Google Sheets + 스크롤 리스트 + 500자 AI 질문 입력)
  4. `pickleball-scoreboard` (로컬 승/패 점수판, AI 무과금)
  5. `water-tracker` (수분 섭취 트래커 + 생성 후 `ml`/`oz`·목표량 설정 변경)
  6. `antigravity-mission-control` (Antigravity 에이전트 상태 탭/목록)

## 빌드 및 검증
```bash
# Android Debug APK 빌드
gradle assembleDebug --no-daemon

# 단위 테스트 + Jetpack Glance 렌더링 테스트 + Robolectric 통합 테스트 + Android Lint
gradle testDebugUnitTest lintDebug --no-daemon

# V8(Node.js vm) 격리 샌드박스 교차 검증
node scripts/verify_v8_sandbox.mjs
```
