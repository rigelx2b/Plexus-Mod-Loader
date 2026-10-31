---
name: plexus-architecture-and-code-style
description: Plexus 모드 로더 저장소에서 Java 클래스·패키지·Gradle 모듈을 새로 만들거나, 코드를 어느 모듈에 둘지 정하거나, 이름을 짓거나 바꾸거나, 책임 경계·의존 방향을 바꾸거나, 모듈 README(정해진 8개 항목)나 ADR을 쓰거나, 클래스·코드 구조 리뷰를 할 때 사용한다. 클래스 하나가 너무 많은 일을 한다(파싱·저장·네트워크가 한 곳에), Manager/Helper/Utils 같은 이름, 거대 클래스 분리, README 없는 모듈처럼 구조 문제를 다루면 코드를 검색하기 전에 먼저 이 Skill을 읽는다. "이거 어디에 넣어야 해?", "이름 괜찮아?", "리팩터링해 줘", "새 모듈 만들어 줘"도 해당한다. 다른 plexus-* Skill이 공통 기준으로 참조한다.
---

# Plexus 모드 로더 아키텍처와 코드 스타일

## 개요

Plexus 모드 로더 코드는 이름만 보아도 역할, 소유 시스템, 의존할 수 있는 계층을 알 수 있어야 한다. 이 Skill은 모든 `plexus-*` Skill의 **공통 규칙**을 담고, 다른 Skill은 이를 반복하지 않는다. 저장소 사실(지원 버전, 검증 명령, 오류 코드 접두사)은 항상 로드되는 `AGENTS.md`에 있으므로 여기서 다시 적지 않는다.

## 공통 규칙 (모든 plexus-* 작업)

1. **기준 문서를 먼저 읽는다.** 필요한 절만 찾아 읽고, 실제로 있는 것만 인용한다.
   - 설계서 `docs/PROJECT_PLAN_AND_DESIGN.md`(절 번호 §로 인용)
   - 현재 구조 `docs/ARCHITECTURE.md`, 모듈 안내 `docs/contributing/modules.md`, 해당 모듈의 `README.md`
   - 결정 기록 `docs/adr/`(목록과 마지막 번호는 `docs/adr/README.md`)
2. **문서와 코드가 충돌하면** 한쪽을 임의로 덮어쓰지 않고 차이를 보고한다. 설계서는 목표, `ARCHITECTURE.md`·ADR·코드는 현재 상태다.
3. **확정된 것과 확인할 것을 구분한다.** 지원 Minecraft 버전·Java 버전·작업 이름은 `gradle/minecraft-versions.properties`와 `AGENTS.md`로 확정돼 있다. 반대로 Minecraft 내부 멤버, 다른 로더(Fabric Loader, Forge, FML)의 동작은 기억으로 단정하지 말고 실제 jar(`javap`)나 해당 버전 소스로 확인한다. 아직 정하지 않은 것만 `TBD`로 둔다.
4. **완료 주장은 실행 결과로만.** 실행하지 못한 검증은 그 사실과 범위를 적는다(설계서 §19).
5. 기존 패턴과 다른 방식을 도입하면 이유와 이점을 설명하고 필요한 부분만 바꾼다. 클래스 로딩·버전 매핑·변환 엔진·브리지 구조 결정은 ADR로 남긴다(다음 번호, 상태 `제안`→`채택`).

## 코드를 둘 곳 — 모듈 지도

| 계층 | 모듈 | 패키지 |
|---|---|---|
| 공개 API (Minecraft 타입 금지) | `plexus-runtime-api`, `plexus-lifecycle-api`, `plexus-event-api`, `plexus-game-api`, `plexus-system-api` | `dev.plexusmodloader.api.*` |
| 런타임 구현 | `plexus-runtime-impl`, `plexus-system-registry`, `plexus-mod-metadata` | `dev.plexusmodloader.runtime.*` 등 |
| 변환 | `plexus-transform-api`(규칙 선언), `plexus-transform-engine`(실행) | `dev.plexusmodloader.internal.transform` |
| 버전별 (Minecraft 이름은 여기에만) | `plexus-version-adapter-api`, `plexus-version-adapter-v<id>`, `plexus-game-v<id>` | `dev.plexusmodloader.game.version.*`, `dev.plexusmodloader.game.layer.*` |
| 다른 로더 | `plexus-bridge-api`(SPI), `plexus-bridge-fabric`, `plexus-bridge-forge` | `dev.plexusmodloader.compat.*` |
| 실행·배포 | `plexus-bootstrap`, `plexus-installer` | |
| 그 밖 | `examples/`, `test-mods/`, `templates/`, `build-logic/`, `site/` | |

- 의존 방향(설계서 §8.1): API → 구현 의존 금지, Minecraft 참조는 버전별 모듈 밖으로 누출 금지, Fabric/Forge 타입은 Native 공개 API의 필수 타입이 되지 않음, 순환 금지.
- `plexus-game-v<id>`를 고치면 다른 지원 버전의 같은 코드에도 반영한다(ADR-0010, ADR-0011). 새 버전 모듈은 `newMinecraftVersion` 작업으로 만든다.
- 새 모듈은 실제 책임 경계가 생길 때만 만든다. 설계서 §8의 목표 모듈 목록을 빈 껍데기로 미리 만들지 않는다.

## 변경 전 조사

- [ ] 같은 기능이 이미 있는지 검색했다(관련 인터페이스, 호출 관계, 테스트)
- [ ] 기존 추상화로 표현할 수 있는지 검토했다 — 중복 프레임워크를 만들지 않는다
- [ ] 위 의존 방향을 지킨다

## 이름 규칙 (설계서 §5.8, §7.1–7.2)

| 접미사/형태 | 의미 |
|---|---|
| `...Definition` | 데이터 정의 (예: `TransformRuleDefinition`) |
| `...Instance` / `...Runtime` | 런타임 객체 |
| `...Policy` | 정책 |
| `...Provider` | 교체 가능한 실행 제공자 |
| `...Registry` | 등록·조회·중복 정책 |
| `...Resolver` | 이름/의존성 해석 (예: `CrossLoaderModResolver`) |
| `...Planner` / `...Executor` | 실행 계획 수립 / 준비된 계획 실행 |
| `...Controller` / `...Coordinator` | 상태 전이·입력 조정 / 여러 구성요소의 순서 조율 |
| `...Access` / `...View` / `...Editor` | 접근 경계 / 제한된 읽기 / 제한된 변경 |
| `...ProblemCode` | 한 영역의 안정적인 오류 코드 목록 |

- `Manager`, `Helper`, `Utils`, `Common`, `Data`, `Service`, `Handler`는 이름만으로 책임이 특정될 때만 쓴다. 대신 `ModDependencyResolver`, `ClassTransformPlanner`처럼 하는 일을 이름에 넣는다.
- ID(모드·시스템·리소스)는 문자열 대신 값 객체. 파일:클래스 = 1:1. 약어는 JVM/API/ID/JSON처럼 널리 알려진 것만.
- 확장 동사를 통일한다: `Observe`, `Configure`, `Register`, `Extend`, `Override`, `Replace`, `Intercept`, `Transform`, `Migrate`(설계서 §4.6). 모호한 `hook()` 대신 `replaceProvider(...)`.

## 구조 규칙

- 모듈 하나 = 책임 하나, 클래스 하나 = 주된 변경 이유 하나. 직렬화·등록·렌더링·네트워크·저장을 한 클래스에 섞지 않는다.
- API 인터페이스와 기본 구현을 분리하고 `@ApiStability`로 안정성 등급을 표시한다 → `plexus-api-design`.
- 새 모듈에는 `README.md`(하는 일 / 소유 / 하지 않는 일 / 의존 / 진입점 / 빌드·테스트 / 흐름 / 제한, 설계서 §7.3)를 두고 `docs/contributing/modules.md`에 추가한다.

## 이름 변경 시

코드·테스트·문서·예제·설정(`plexus.mod.json`, Gradle, `settings.gradle.kts`, `.run/`, `site/`)의 참조를 함께 고치고, 남은 참조가 없는지 검색으로 확인한다.

## 흔한 실수

- 설계서의 개념 예시 코드(§5.2, §5.6)를 확정 API로 취급 → 실제 API는 `docs/API_CATALOG.md`와 코드가 기준.
- 버전별 코드를 한 버전에만 고치고 다른 버전 모듈을 잊음.
