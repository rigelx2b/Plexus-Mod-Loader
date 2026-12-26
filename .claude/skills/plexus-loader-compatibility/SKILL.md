---
name: plexus-loader-compatibility
description: Plexus 모드 로더에서 Fabric 모드·Forge/NeoForge 모드·Quilt 모드·Plexus(Native) 모드의 로딩과 혼합 실행, 로더를 넘는 의존·차단 연쇄, 로더 브리지(plexus-bridge-fabric/forge, ModLoaderBridge) 설계, Fabric Loader API·Mixin·중첩 jar·class tweaker 지원, Forge를 Plexus 모드 로더로 실행(ADR-0021), 특정 모드가 왜 로드되지 않는지(PLEXUS-COMPAT-* 코드) 조사, 실제 모드 묶음(compatibilityCorpus)·호환성 행렬(compatibilityMatrix) 실행과 결과 해석, test-mods 추가, docs/COMPATIBILITY.md 갱신을 다룰 때 사용한다. "이 모드 돌아가?", "Sodium/Lithium/JEI 같은 모드 지원해 줘", "모드끼리 크래시 안 나게 해 줘" 같은 요청이면 쓴다.
---

# Plexus 모드 로더 로더 호환성

**공통 기준:** `plexus-architecture-and-code-style`.

## 현재 상태 — 먼저 읽기

지원 상태의 기준은 `docs/COMPATIBILITY.md`의 "현재 지원 상태" 표다. 작업 전에 그 표와 관련 ADR을 읽는다. 아래는 대략이며 표와 다르면 표가 맞다(2026-10-23 기준):

- Plexus(Native) 모드: `Verified`
- Fabric: 진입점·Fabric Loader API·언어 어댑터·중첩 jar·Mixin/MixinExtras·class tweaker·`@Environment`는 `Verified`, Fabric Loader 내부 클래스는 실제 모드가 쓰는 것만 `Partial`
- Quilt: `Untested`(읽지 않음)
- NeoForge 모드: `Blocked`(진단 전용 `PLEXUS-COMPAT-200..205`)
- MinecraftForge 모드: `Experimental` — Plexus 모드 로더가 Forge와 FML을 실행하고 Forge 모드를 FML에 넘긴다(ADR-0021, ADR-0024, ADR-0025). Fabric 모드와 함께 실행하는 경로도 있고, 맞지 않는 mixin은 `138`·`139`, Forge가 바꾼 멤버는 `212..214`

관련 ADR: 브리지 0009, 로더를 넘는 의존과 링크 검사 0014, 중첩 jar 0015, Fabric Loader API 0016, class tweaker 0018, Mixin과 런타임 충실도 0020, Forge 0021·0024, 다른 로더의 모드 목록 0025.

## 상태 표기

| 상태 | 의미 |
|---|---|
| `Verified` | 정해진 테스트 계획 통과 |
| `Partial` | 동작하지만 알려진 기능 제한 |
| `Experimental` | 일부 실험만 통과 |
| `Blocked` | 알려진 이유로 실행하지 않음 |
| `Untested` | 검증 안 됨 (기본값) |

jar가 로드됐다는 사실만으로 호환된다고 쓰지 않는다. 호환성 주장은 `compatibilityMatrix`·`compatibilityCorpus` 결과와 `docs/COMPATIBILITY.md`로만 한다(AGENTS.md).

## 핵심 원칙 — 크래시 대신 판정

모든 모드는 게임 코드가 돌기 전에 **로드하거나, 이유(오류 코드)와 함께 제외**한다. 판정 흐름은 `docs/ARCHITECTURE.md`의 시작 단계 설명에 있다.

- 브리지(`ModLoaderBridge`, `plexus-bridge-api`)가 메타데이터와 기능을 보고 판정한다. 브리지는 판정만 한다.
- `CrossLoaderModResolver`가 로더를 넘는 필수 의존·버전·`breaks`·ID 중복을 정하고, `ModLinkVerifier`가 이 게임 버전에 없는 클래스·멤버 참조를 막는다(`PLEXUS-COMPAT-111..119` 등). 막힌 모드에 의존하는 모드는 연쇄로 막히고 모든 이유를 받는다(`114`).
- Plexus 모드가 막힌 외부 모드에 의존하면 시작을 멈추고 알린다(`PLEXUS-DEPENDENCY-009`).
- 새 판정에는 새 오류 코드를 쓴다. 기존 코드의 의미를 바꾸지 않고, 폐기 번호는 다시 쓰지 않는다(예: `104`).

## 모드 하나를 조사할 때

1. **메타데이터:** 로더 종류(`fabric.mod.json` / `META-INF/mods.toml`·`neoforge.mods.toml` / `quilt.mod.json` / `plexus.mod.json`), ID·버전, 대상 Minecraft·Java, 의존성(중첩 jar 포함), 진입점.
2. **판정 결과 확인:** 실행 로그나 corpus 결과의 오류 코드를 읽고 막힌 이유를 찾는다. 실제 모드 묶음에 있는 모드면 `plexus-bootstrap/compat/mod-corpus-<버전>.json`과 마지막 결과를 본다.
3. **기능 축별로 평가** — 한 줄 판정 금지: 메타데이터 · 초기화/생명주기 · API 호출 · 이벤트 · 레지스트리 · 리소스 · 클래스 변환(Mixin, access widener/class tweaker, coremod/AT) · 네트워크 · 저장/월드 · 클라이언트 전용 코드.
4. **알려진 위험**(설계서 §13.3)을 확인한다: 같은 클래스를 다른 단계에서 변환, 매핑 체계 차이, 이벤트 순서·등록 수명 차이, 로더 내부 구현 가정, 클라이언트 전용 클래스의 서버 로딩.
5. **출처:** 로더 동작은 해당 버전의 공식 문서·소스(Fabric Loader 0.19.x, Forge/FML 소스 jar)로 확인한다. 기억으로 단정하지 않는다.

## 실패 기록

모드 ID · 모드 버전 · Minecraft 버전 · 로더/브리지 · 대상 클래스/시스템 · 실패 단계 · 오류 코드 · 원인 · 현재 상태를 함께 남긴다.

## 충돌

서로 다른 모드가 같은 클래스/메서드를 변환하거나 같은 ID·같은 시스템 교체를 요구하면 하나를 자동으로 고르지 말고 **명시적 충돌 리포트**(두 모드 ID, 대상, 해결 방법)를 낸다.

## 실행 경로 분리 (설계서 §13.4)

- 기존 Fabric/Forge 모드는 원래 API 의미와 생명주기를 보존하는 경로로 돈다(Fabric 진입점은 Fabric Loader와 같은 게임 내 지점, ADR-0020). Plexus 모드는 그보다 먼저 초기화되므로, Plexus 모드가 Fabric 모드에 의존해도 그 초기화가 먼저 끝난다고 보장하지 않는다.
- 브리지 타입이 Native 공개 API에 새어 들지 않게 한다. 기존 모드를 Native로 "자동 변환"했다고 주장하지 않는다.
- 호환 경로의 비용은 따로 측정한다 → `plexus-performance-validation`.

## 검증

| 목적 | 방법 |
|---|---|
| 한 가지 경우 재현 | `test-mods/<이름>` 작은 모드 + `settings.gradle.kts` include + `test-mods/README.md` 표 + `compatibilityMatrix` 시나리오 |
| 혼합 행렬·의존 연쇄·회귀 | `:plexus-bootstrap:compatibilityMatrix` (헤드리스) |
| 실제 모드 | `:plexus-bootstrap:compatibilityCorpus` (Modrinth, 네트워크), 클라이언트까지는 `corpusFabricClient`(창) |
| Forge 실행 | `forgeGameTest`, `forgeServerBoot` (26.2, 첫 실행 네트워크), 실제 Forge 모드 묶음 `corpusForge`·`corpusForgeServer`·`corpusForgeClient`(창) |
| Fabric + Forge 함께 | `corpusFabricForge`, `forgeFabricGameTest` |

지원 버전마다 결과가 다를 수 있으니 26.1과 26.2를 따로 적는다. 결과가 바뀌면 `docs/COMPATIBILITY.md`(날짜, 숫자, 근거 작업)와 CHANGELOG를 갱신한다. 테스트하지 않은 조합은 `Untested`.
