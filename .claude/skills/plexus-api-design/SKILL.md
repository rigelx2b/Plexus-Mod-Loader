---
name: plexus-api-design
description: Plexus 모드 로더 Native API(Plexus 모드가 쓰는 dev.plexusmodloader.api.* — 이벤트, 레지스트리, 블록·아이템·엔티티 콘텐츠, 월드, 명령, 네트워크, 저장, 리소스, 렌더링·클라이언트, 게임 테스트, 시스템 교체 SystemProvider 등)를 새로 설계·추가·확장·이름 변경·폐기·리뷰하거나, API 안정성 등급(@ApiStability)·스레드 규칙·호출 시점·JavaDoc·예제를 정할 때 사용한다. "모드 개발자가 X를 할 수 있게 해 줘", "Fabric API의 Y 같은 기능 추가해 줘"처럼 새 모드 기능을 여는 요청도 여기에 해당한다.
---

# Plexus 모드 로더 API 설계

**공통 기준:** `plexus-architecture-and-code-style`.

## 개요

Plexus 모드 로더 API는 Level 1(선언형) → Level 2(시스템 확장) → Level 3(고급 훅) → Level 4(저수준 변환)로 나뉜다(설계서 §5.1). 일반 작업은 낮은 레벨에서 끝나야 하고, 내부 구현·변환 엔진·Minecraft 타입은 공개 API로 새어 나오지 않아야 한다.

## 먼저 볼 곳

- 현재 API 목록 `docs/API_CATALOG.md`, 모드 개발자용 설명 `docs/NATIVE_API.md`, 다른 로더와의 기능 대비 `docs/API_PARITY_ROADMAP.md`, 경계 `docs/architecture/API_BOUNDARIES.md`
- 구조: 공개 타입은 `plexus-*-api` 모듈의 `dev.plexusmodloader.api.*`(콘텐츠·월드·엔티티·명령 등 게임 기능은 `plexus-game-api`), 구현은 지원 버전마다 `plexus-game-v<id>`의 `dev.plexusmodloader.game.layer.*`(ADR-0010)
- 같은 일을 하는 API가 이미 있는지, 기존 API가 쓰는 동사와 패턴을 검색한다

## 새 API에서 정할 것

| 항목 | 내용 |
|---|---|
| 목적·레벨 | Level 1–4 중 어디인가. 더 낮은 레벨로 되면 그쪽 |
| 지원 동작 | `READ`/`WRITE`/`REGISTER`/`EXTEND`/`REPLACE`/`INTERCEPT`/`TRANSFORM`/`MIGRATE`/`INSPECT` (설계서 §5.4) |
| 안정성 등급 | `@ApiStability(StabilityLevel.X)` — `STABLE`/`PREVIEW`/`VERSION_BOUND`/`INTERNAL`/`UNSAFE`(`dev.plexusmodloader.api.stability`). 새 API는 보통 `PREVIEW`로 시작 |
| 실행 환경 | 공통/클라이언트/서버. 클라이언트 전용 타입은 서버에서 로드되지 않게 분리 |
| 스레드 | 게임(메인) 스레드 전용 / 병렬 가능 / 비동기 — 명시 |
| 호출 시점 | 허용되는 생명주기 단계. 늦은 등록 같은 잘못된 단계 호출은 원인이 담긴 오류 |
| 실패 조건 | 잘못된 ID, 중복 등록 등 → 안정적인 오류 코드 + 메시지 |
| 성능 | 핫 경로 여부, 할당, 가상 호출 비용 |
| 호환성 | 지원 Minecraft 버전 전부에서 구현되는가(`VERSION_BOUND`이면 범위 명시), 기능 권한 ID(설계서 §5.4.1) |

## 설계 규칙

- **같은 개념 = 같은 동사.** 등록을 `register`/`add`/`create`/`install`로 제각각 부르지 않는다. 새로 정하기 전에 기존 API의 동사를 따른다.
- 모든 API에 빌더를 강제하지 않는다. 동작 의미에 맞는 형태를 고른다. 식별자는 네임스페이스 + 로컬 ID 값 객체.
- `dev.plexusmodloader.api.*`에는 Minecraft 타입을 노출하지 않는다. 구현은 `plexus-game-v<id>`에서 하고, **지원하는 모든 버전 모듈에** 같은 동작으로 구현한다. 한 버전에서 못 하는 기능은 조용히 무시하지 말고 `unsupported(reason)` 같은 명확한 결과로 알린다.
- 대상 Minecraft 멤버는 `javap`로 실제 jar에서 확인한 뒤 쓴다 → `plexus-bytecode-and-internals`.
- 교체 가능한 시스템은 계약을 갖는다: 시스템 ID, 소유 범위, 기본 구현, 생명주기, 의존 시스템, 교체 가능/금지 지점, 스레드, 데이터 소유권, 오류·복구, 버전 정책, 테스트 더블(설계서 §4.3, §5.6, ADR-0006). 교체와 확장을 구분하고, 충돌하면 추측하지 말고 진단한다.
- 저장 형식·네트워크 프로토콜은 스키마/프로토콜 버전과 마이그레이션 정책을 갖는다.
- 공개 API를 바꾸거나 지우면 SDK 사용자에게 영향이 있다. 이름 변경·폐기는 `PREVIEW`라도 CHANGELOG에 적고, `STABLE`은 폐기 기간을 둔다.

## 완료 기준 (설계서 §5.9, AGENTS.md 원칙 4)

- [ ] 공개 타입 + `@ApiStability` + JavaDoc(목적, 호출 시점, 스레드, 실패 조건, 지원 버전)
- [ ] 단위·계약 테스트(정상·오류 경로)와, 게임 안 동작이면 게임 테스트(`examples/native-showcase-mod`의 테스트를 `:plexus-bootstrap:nativeApiGameTests`로 실행) — 지원 버전 모두에서
- [ ] 컴파일되는 짧은 예제(`examples/`) 또는 개념 예제임을 명시
- [ ] `docs/API_CATALOG.md`·`docs/NATIVE_API.md` 갱신, CHANGELOG 항목
- [ ] SDK에 영향이 있으면 `publishSdk`로 확인(`examples/crystal-garden`은 별도 프로젝트, AGENTS.md 참고)
