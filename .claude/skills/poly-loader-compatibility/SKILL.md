---
name: poly-loader-compatibility
description: Poly 모드 로더에서 Fabric 모드·Forge(NeoForge 포함) 모드·Poly 모드 로더 Native 모드의 로딩, 혼합 실행, 브리지(Fabric Bridge/Forge Bridge) 설계, 특정 모드의 호환성 조사·분류·실패 원인 분석, 호환성 매트릭스 작성을 다룰 때 사용한다.
---

# Poly 모드 로더 로더 호환성

**REQUIRED BACKGROUND:** `poly-architecture-and-code-style`의 공통 규칙.

## 개요

Forge·Fabric·Poly 모드 로더 Native 혼합 실행은 **장기 목표이지 구현된 기능이 아니다.** JAR가 로드됐다는 사실만으로 호환된다고 표기하지 않는다(설계서 §13.3).

## 호환성 상태 (설계서 §13.3 기준)

| 상태 | 의미 |
|---|---|
| `Verified` | 정해진 테스트 계획 통과 |
| `Partial` | 동작하지만 알려진 기능 제한 있음 |
| `Experimental` | 일부 실험만 통과 |
| `Blocked` | 알려진 문제로 실행 불가 |
| `Untested` | 검증 안 됨 (기본값) |

저장소에 다른 표준이 이미 있으면 그것을 따르고 차이를 보고한다.

## 모드 하나를 조사할 때

1. **메타데이터 확인:** 로더 종류(`fabric.mod.json` / `META-INF/mods.toml`·`neoforge.mods.toml` / `poly.mod.json`), 모드 ID·버전, 대상 Minecraft·Java 버전, 의존성(중첩 JAR 포함), 진입점.
2. **기능 축별로 분리 평가** — 한 줄 판정 금지:
   메타데이터 · 초기화/생명주기 · API 호출 · 이벤트 · 레지스트리 · 리소스 · 클래스 변환(Mixin, access widener, coremod/AT) · 네트워크 · 저장/월드
3. **알려진 위험 기록** (설계서 §13.3): 같은 클래스를 다른 단계에서 변환, 매핑 체계 차이, 이벤트 순서·등록 수명 차이, 로더 내부 구현 가정, 클라이언트 전용 클래스의 서버 로딩.
4. **출처 확인:** 로더 동작은 해당 버전의 공식 문서·소스로 확인한다. 기억이나 추측으로 단정하지 않는다.

## 실패 기록 형식

각 실패는 다음을 연결한다: 모드 ID · 모드 버전 · Minecraft 버전 · 로더 브리지 버전 · 대상 클래스/시스템 · 실패 단계 · 원인 · 현재 상태.

## 충돌

서로 다른 모드가 같은 클래스/메서드를 변환하거나 같은 식별자·같은 시스템 교체를 요구하면 자동으로 하나를 고르지 말고 **명시적 충돌 리포트**(두 모드 ID, 충돌 대상, 필요한 해결 방법)를 낸다.

## 실행 경로 분리 (설계서 §13.4)

- 기존 Fabric/Forge 모드 → 원래 API 의미와 생명주기를 **보존**하는 호환 경로.
- Poly 모드 로더 Native 모드 → 시스템 계약과 최적화 경로.
- 최적화가 호환 모드의 의미를 바꾸지 않는지 테스트로 확인한다. 호환 경로의 비용은 따로 측정한다 → `poly-performance-validation`.
- 기존 모드를 Native로 "자동 변환"했다고 주장하지 않는다.
- 브리지(`compat.fabric`, `compat.forge`)는 Native API 구현 세부가 아니라 공통 런타임 계약에 연결한다. 브리지 타입이 Native 공개 API에 새어 들지 않게 한다.

## 테스트 범위

작고 명확한 호환 테스트 묶음부터 시작한다. 혼합 행렬(설계서 §15.4): Native / Fabric / Forge 단독, Native+Fabric, Native+Forge, Fabric+Forge, Native+Fabric+Forge. 각 조합에 버전·모드 목록·실행 환경·결과·알려진 문제를 남긴다. 테스트하지 않은 조합은 `Untested`.
