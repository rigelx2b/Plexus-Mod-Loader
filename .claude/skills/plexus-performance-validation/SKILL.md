---
name: plexus-performance-validation
description: Plexus 모드 로더에서 FPS·프레임 시간·서버 틱(TPS/MSPT)·시작 시간·힙·GC·할당률을 측정하거나, tickBenchmark·startupBenchmark·frameBenchmark(및 Fabric 변형) 실행·결과 해석, JMH/JFR 계획, 최적화 전후 비교, docs/PERFORMANCE.md 갱신을 할 때, 또는 "더 빠르다/가볍다/렉이 줄었다" 같은 성능 주장을 하거나 검토할 때 사용한다. 캐시·병렬화·객체 풀 같은 최적화를 넣으려 할 때와 PlexusBoost 계획(docs/PLEXUS_BOOST_PLAN.md)을 다룰 때도 쓴다.
---

# Plexus 모드 로더 성능 검증

**공통 기준:** `plexus-architecture-and-code-style`.

## 개요

측정하지 않은 성능 우위는 주장하지 않는다. 차이가 측정 잡음 안이면 "개선"이나 "저하"라고 쓰지 않는다. 설계서 §14.3의 수치(프레임 p95 5%, 틱 p95 10%, 피크 힙 10%)는 **목표이지 결과가 아니다.** 성능 주장은 벤치마크 결과와 `docs/PERFORMANCE.md`로만 한다(AGENTS.md).

## 기존 측정 — 먼저 읽기

`docs/PERFORMANCE.md`에 측정 1–5(시작~종료, 틱·힙·GC, 힙 고정 틱, 클라이언트 프레임, Fabric 모드 묶음)와 "측정하지 않은 것" 목록이 있다. 원시 결과는 `docs/benchmarks/<날짜>-<종류>.json`. 새 측정은 같은 형식으로 다음 번호를 붙인다.

## 도구

| 대상 | 작업 / 도구 |
|---|---|
| 바닐라 대 Plexus 모드 로더 시작 시간 | `:plexus-bootstrap:startupBenchmark` |
| 서버 틱 시간·힙·GC | `:plexus-bootstrap:tickBenchmark` (헤드리스, 약 7분). 메모리 비교는 `-PtickBenchmarkHeap=2g`로 힙 고정. 반복·길이 `-PtickBenchmarkRuns`, `-PtickBenchmarkTicks` |
| 실제 Fabric 모드를 넣은 Plexus 모드 로더 | `startupBenchmarkFabric`, `tickBenchmarkFabric` — **Fabric Loader와의 비교가 아님** |
| 클라이언트 프레임 시간 | `:plexus-bootstrap:frameBenchmark` (창 12번, `-PframeBenchmarkRuns`·`Seconds`·`Cooldown`) |
| 분리된 로직(이벤트 디스패치, 변환 계획) | JMH — 아직 없음. 추가하면 게임 전체 성능을 대신하지 않는다 |
| 실제 JVM의 CPU·할당·GC | JFR(`jfr`, `jcmd`는 JDK 25 `bin`) |

### frameBenchmark 주의

이 개발 PC에서 `frameBenchmark`가 창을 연달아 다시 열 때 GPU 드라이버 오류(0xD1)로 Windows가 재부팅된 적이 있다(CHANGELOG 2026-10-21). 헤드리스 검증과 다른 벤치마크를 모두 마친 뒤 **마지막에 단독으로** 실행하고, 창 사이 대기(기본 20초)를 줄이지 않는다. 실행 전 사용자에게 창이 열린다고 알린다.

## 측정 항목 — 평균만 보고하지 않는다

- 프레임 시간 p50/p95/p99 (FPS 평균은 보조)
- 서버 틱 시간 p50/p95/p99, 50ms 초과 빈도, 20 TPS 유지율
- 시작 시간(모드 검색·판정·변환 포함), 피크 힙, GC 횟수·정지 시간, 할당률

## 환경 기록

CPU / GPU / RAM / OS / JDK와 JVM 인수 / Minecraft 버전 / 그래픽 설정 / 월드·시드 / 모드 목록과 버전 / Plexus 모드 로더 커밋. 벤치마크 작업이 남기는 JSON에 빠진 항목은 보고서에 적는다.

## 시나리오 — 각각 따로 보고

바닐라 · Plexus 모드 로더 빈 환경 · Plexus 모드 · Fabric 모드 묶음 · 혼합. 로더 비용과 모드 비용을 섞어 결론 내지 않는다.

## 반복과 잡음

- 워밍업과 측정 구간을 나눈다. 반복 수(최소 5회 권장)를 명시하고, 못 채우면 제한 사항으로 적는다.
- 분산/신뢰구간을 함께 낸다. 구간이 겹치면 "유의한 차이 없음".
- 바닐라와 Plexus 모드 로더는 같은 세션에서 번갈아 실행해 열·백그라운드 부하 차이를 줄인다(기존 작업이 이렇게 한다).
- 실행 명령, 인수, 원시 데이터를 저장해 재현 가능하게 한다.

## 최적화 원칙

- 객체 풀, 전역 캐시, 비동기화, 병렬화는 **측정 데이터 + 스레드 안전성 근거**가 있을 때만 넣는다.
- 캐시에는 키, 무효화 조건, 크기 상한이 있어야 한다.
- 월드 변경은 올바른 스레드에서만. 비동기 결과의 적용 시점과 동기화를 명시한다.
- 최적화 전후 기능 테스트와 월드 저장·불러오기 무결성(`worldCreateSaveTest`, `clientWorldReloadTest`)을 확인한다 → `plexus-testing-and-diagnostics`.
- 호환 모드(Fabric 등)의 의미를 바꾸는 최적화는 넣지 않는다 → `plexus-loader-compatibility`.

## 보고 형식

환경 표 → 시나리오별 지표 표(p50/p95/p99, 반복 수, 분산) → 결론(유의/비유의) → 제한 사항 → 원시 데이터 위치. 실제로 실행하지 않았으면 "계획"이라고 쓴다. `docs/PERFORMANCE.md`의 "측정하지 않은 것" 목록도 갱신한다.
