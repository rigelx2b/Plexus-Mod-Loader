---
name: plexus-testing-and-diagnostics
description: Plexus 모드 로더에서 버그를 고칠 때(NullPointerException 같은 예외, 잘못된 동작, 작은 수정이라도 — 재현 테스트를 먼저 쓰는 절차가 여기 있다), 코드 변경을 검증할 때, 단위·계약·게임 테스트·통합·호환성 테스트를 추가할 때, 새 오류 코드(PLEXUS-METADATA/DEPENDENCY/COMPAT/TRANSFORM 등)의 번호를 정하거나 오류 메시지·로그·진단 리포트를 설계·개선할 때, 테스트 실패·Gradle 작업 실패·게임 크래시 리포트·latest.log를 분석할 때 사용한다. 코드를 고치거나 검색하기 전에 먼저 읽는다. "왜 실패해?", "크래시 났어", "이 버그 고쳐줘", "오류 코드 추가", "테스트 추가해 줘", "완료됐는지 검증해 줘" 같은 요청이면 쓴다.
---

# Plexus 모드 로더 테스트와 진단

**공통 기준:** `plexus-architecture-and-code-style`. 검증 명령 목록은 `AGENTS.md`.

## 개요

실행하지 않은 테스트는 통과한 것이 아니다. 오류는 개발자가 원인을 좁힐 수 있는 정보를 담아야 한다(설계서 §17).

## 테스트 종류와 위치

| 변경 대상 | 테스트 |
|---|---|
| 작은 로직(메타데이터 파싱, 의존성 그래프, 버전 범위, 캐시 무효화) | 모듈의 `src/test` 단위 테스트 (JUnit 6, `check`) |
| 공개 API 계약, 시스템 등록·교체·충돌 규칙 | 계약 테스트 |
| 바이트코드 변환 | 변환 테스트 → `plexus-bytecode-and-internals` |
| 게임 안 동작(Native API, 월드, 등록) | Mojang 게임 테스트: 모드의 테스트를 `gameTests "-PplexusTests=<mod>:*"`로, Native API는 `:plexus-bootstrap:nativeApiGameTests` |
| 시작·월드 생성·저장·재열기 | `worldCreateSaveTest`, `serverBootSmokeTest`, `clientWorldReloadTest`(창) |
| 다른 로더 모드와 공존 | `test-mods/` 픽스처 + `compatibilityMatrix` → `plexus-loader-compatibility` |
| build-logic 작업 | `build-logic/src/test` + `-p build-logic check` |

지원 Minecraft 버전마다 동작이 다를 수 있다. 버전별 모듈을 고쳤으면 다른 버전도 검증하거나(`-PplexusMinecraft=26.1`) 검증하지 못했다고 적는다.

## 버그 수정 절차

1. 재현을 **실패하는 테스트로 먼저 고정**하고 실제로 실패하는지 확인한다.
2. 원인을 고친다(증상 덮기 금지).
3. 그 테스트 + 관련 테스트 + 바꾼 범위에 맞는 검증(`plexus-java-gradle-intellij`의 "어떤 검증을 돌릴까")을 실행한다.

## 실패 분석

- Gradle 실패: 맨 처음 오류부터 읽는다. 테스트 실패는 `<모듈>/build/reports/tests/` 또는 `build/test-results/`의 XML에서 실제 메시지와 스택을 본다.
- 게임 실행 실패: 작업이 출력하는 실행 폴더의 `logs/latest.log`, `crash-reports/`를 읽고 Plexus 모드 로더 오류 코드(`PLEXUS-*`)와 첫 예외의 원인(`Caused by`)을 찾는다.
- 환경 문제를 먼저 배제한다: `JAVA_HOME` 미설정, PKIX 인증서 오류(`plexus-java-gradle-intellij`), 네트워크가 필요한 작업의 오프라인 실행.
- PC가 재부팅됐거나 창 작업 중 멈췄다면 GPU 드라이버 문제일 수 있다 → `plexus-performance-validation`의 frameBenchmark 주의.

## 반드시 다루는 실패 시나리오 (설계서 §15)

누락 의존성 · 순환 의존성 · 중복 ID · 잘못된 메타데이터 · 잘못된 로딩 단계 호출 · 변환 충돌 · 지원하지 않는 대상 클래스 · 전용 서버의 클라이언트 클래스 참조 · 깨진 jar · 저장 호환성(저장→종료→재실행→불러오기). `test-mods/`에 이미 있는 픽스처를 재사용한다.

## 오류 코드

- 접두사는 AGENTS.md 목록을 따른다. 영역별 목록은 `...ProblemCode` 클래스(예: `TransformProblemCode`, `MetadataProblemCode`, `DependencyProblemCode`)나 브리지 코드에 있다.
- 새 코드를 붙이기 전에 저장소 전체에서 그 접두사의 최대 번호를 검색해 다음 번호를 쓴다(예: `rg "PLEXUS-COMPAT-1[0-9]{2}"`).
- 기존 코드의 의미를 바꾸지 않는다. 더 쓰지 않는 코드는 폐기로 표시하고 번호를 다시 쓰지 않는다(`PLEXUS-COMPAT-104`).

## 오류 메시지

포함: 오류 코드 · 실패 단계 · 모드 ID와 버전 · Minecraft/Java 버전 · 관련 시스템/규칙 ID · 대상 클래스/메서드 · 원인 · 자동 해결 시도 여부 · 가능한 해결책. 사용자가 읽는 메시지는 무엇을 하면 되는지로 끝낸다.

제외: 비밀 키·토큰·인증 정보, 사용자 홈 전체 경로 같은 개인 정보, 임의 파일 내용. 로그 레벨 `TRACE`/`DEBUG`/`INFO`/`WARN`/`ERROR`를 일관되게.

## 금지

- 테스트를 통과시키려고 검증·단언을 지우거나 `@Disabled` 처리
- 예외를 광범위하게 삼키기(`catch (Exception e) {}`)
- 실패를 성공처럼 기록

## 결과 보고

실행한 명령 · 성공/실패/스킵 수 · 새 테스트가 실제로 실행됐는지(리포트에 이름이 나오는지) · 실행하지 못한 검증과 이유. 이 정보 없이 "검증 완료"라고 쓰지 않는다.
