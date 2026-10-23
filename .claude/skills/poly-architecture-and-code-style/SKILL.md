---
name: poly-architecture-and-code-style
description: Poly 모드 로더 저장소에서 Java 클래스·패키지·Gradle 모듈을 새로 만들거나, 이름을 정하거나 바꾸거나, 책임 경계·의존 방향을 바꾸거나, 구조·네이밍 리뷰를 요청받았을 때 사용한다. 다른 poly-* Skill이 공통 기준으로 참조한다.
---

# Poly 모드 로더 아키텍처와 코드 스타일

## 개요

Poly 모드 로더 코드는 이름만 보아도 역할·소유 시스템·의존 가능 계층을 알 수 있어야 한다. 이 Skill은 모든 `poly-*` Skill의 **공통 규칙**을 담는다. 다른 Skill은 이 규칙을 반복하지 않는다.

## 공통 규칙 (모든 poly-* 작업)

1. **기준 문서 먼저 읽기.** 아래 순서로 찾고, 실제로 있는 것만 인용한다.
   - `docs/PROJECT_PLAN_AND_DESIGN.md` 또는 `VOID_MOD_LOADER_PROJECT_PLAN_AND_DESIGN_v3.md` (이하 "설계서")
   - `VOID_MOD_LOADER_PROJECT_SPEC.md`, `README.md`, `AGENTS.md`, `CLAUDE.md`, `docs/adr/`
   - `settings.gradle.kts`, 각 `build.gradle.kts`, `gradle/libs.versions.toml`
   - 설계서를 찾지 못하면 내용을 추측하지 말고 사용자에게 위치를 묻는다.
2. **문서와 코드가 충돌하면 한쪽을 임의로 덮어쓰지 않고 차이를 보고한다.**
3. **미확정 사항은 `TBD`로 남긴다.** 특히 Minecraft 대상 버전, Java 버전, Gradle 작업 이름(`runClient` 등), 매핑 체계, 상수 표기 규칙(설계서 §7.2)은 저장소에서 확정 근거를 찾기 전까지 단정하지 않는다.
4. **완료 주장은 실행 결과로만.** 빌드·테스트를 실행하지 못했으면 그 사실과 검증하지 못한 범위를 적는다(설계서 §19-14).
5. 기존 패턴과 다른 방식을 도입하면 이유와 이점을 설명하고, 필요한 부분만 바꾼다. 주요 구조 결정은 `docs/adr/`에 ADR로 남긴다(설계서 §7.6).

## 변경 전 조사 체크리스트

- [ ] 관련 모듈·인터페이스·호출 관계·테스트를 검색했다 (같은 기능이 이미 있는지 포함)
- [ ] 새 기능을 기존 추상화로 표현할 수 있는지 검토했다 — 중복 프레임워크 금지
- [ ] 의존 방향이 설계서 §8.1을 따른다: API 모듈 → 구현체 의존 금지, 버전별 Minecraft 참조는 `game.version.*` 밖으로 누출 금지, Fabric/Forge 타입이 Native 공개 API의 필수 타입이 되지 않음, 순환 의존 금지

## 이름 규칙 (설계서 §5.8, §7.1–7.2, §9)

| 접미사/형태 | 의미 |
|---|---|
| `...Definition` | 데이터 정의 |
| `...Instance` / `...Runtime` | 런타임 객체 |
| `...Policy` | 정책 |
| `...Provider` | 교체 가능한 실행 제공자 |
| `...Registry` | 등록·조회·중복 정책 |
| `...Resolver` | 이름/의존성 해석 |
| `...Planner` / `...Executor` | 실행 계획 수립 / 준비된 계획 실행 |
| `...Controller` / `...Coordinator` | 상태 전이·입력 조정 / 여러 구성요소의 수명·순서 조율 |
| `...Access` / `...View` / `...Editor` | 접근 경계 / 제한된 읽기 / 제한된 변경 |

- 패키지 루트: `dev.polymodloader` (설계서 §7.7 패키지 지도 참고). 브랜드 문자열을 곳곳에 하드코딩하지 않는다.
- `Manager`, `Helper`, `Utils`, `Common`, `Data`, `Service`, `Handler`는 이름만으로 책임이 특정될 때만 사용한다. 예: `ModDependencyResolver`, `ClassTransformPlanner`, `WorldTickScheduler`.
- ID(모드·시스템·리소스)는 문자열 대신 값 객체. 오류에는 안정적인 오류 코드(예: `POLY-TRANSFORM-003`).
- 파일:클래스 = 1:1. 약어는 JVM/API/ID/JSON 등 널리 알려진 것만.

## 구조 규칙

- 모듈 하나 = 책임 하나. 클래스 하나 = 주된 변경 이유 하나. 직렬화·등록·렌더링·네트워크·저장을 한 클래스에 섞지 않는다.
- API 인터페이스와 기본 구현을 분리한다. 공개 여부와 안정성 등급(`STABLE`/`PREVIEW`/`VERSION_BOUND`/`INTERNAL`/`UNSAFE`)을 명시한다.
- 거대 클래스, 전역 신(God) 객체, 순환 의존을 만들지 않는다.
- 새 모듈에는 `README.md`(하는 일 / 소유 / 하지 않는 일 / 의존 / 진입점 / 빌드·테스트 명령 / 대표 흐름 / 알려진 제한)를 둔다(설계서 §7.3).
- 확장 동사는 의미를 통일한다: `Observe`, `Configure`, `Register`, `Extend`, `Override`, `Replace`, `Intercept`, `Transform`, `Migrate` (설계서 §4.6). 모호한 `hook()` 대신 `replaceProvider(...)`, `interceptCall(...)`.

## 이름 변경 시

코드·테스트·문서·예제·설정(`poly.mod.json`, Gradle, `.run/`)의 참조를 함께 갱신하고, 남은 참조가 없는지 검색으로 확인한다.

## 흔한 실수

- 설계서의 목표 모듈 목록(§8)을 빈 껍데기 모듈로 한꺼번에 생성 → 실제 구현 경계가 생길 때만 추가한다.
- 설계서의 개념 예시 코드(§5.2, §5.6)를 확정 API로 취급 → "개념 예시"임을 유지한다.
