---
name: poly-api-design
description: Poly 모드 로더의 공개 API(이벤트, 레지스트리, 콘텐츠, 월드, 엔티티, 렌더링, UI, 네트워크, 저장, 명령, 시스템 교체 SystemProvider 등)를 새로 설계·추가·이름 변경·리뷰하거나, API 분류·안정성 등급·스레드 규칙·JavaDoc을 정해야 할 때 사용한다.
---

# Poly 모드 로더 API 설계

**REQUIRED BACKGROUND:** `poly-architecture-and-code-style`의 공통 규칙과 이름 규칙.

## 개요

Poly 모드 로더 API는 Level 1(선언형) → Level 2(시스템 확장) → Level 3(고급 훅) → Level 4(저수준 변환)로 계층화된다(설계서 §5.1). 일반 작업은 낮은 레벨에서 끝나야 하고, 내부 구현과 변환 엔진 타입은 일반 모드 API로 새어 나오지 않아야 한다.

## API 영역 분류

필요할 때 아래 영역으로 나눈다. 이 목록을 Gradle 모듈 수에 기계적으로 대응시키지 않는다 — 모듈 경계는 의존성과 규모를 검토한 뒤 결정한다. 패키지 위치는 설계서 §7.7 `dev.polymodloader.api.*` 지도를 따른다.

`runtime` · `lifecycle` · `events` · `registry` · `content` · `world` · `entity` · `physics` · `gameplay` · `rendering` · `ui` · `resources` · `audio` · `network` · `persistence` · `commands` · `access` · `transformation` · `compatibility` · `devtools` · `diagnostics`

## 새 API 설계 시 반드시 정할 것

| 항목 | 내용 |
|---|---|
| 목적·레벨 | Level 1–4 중 어디인가. 더 낮은 레벨로 해결 가능하면 그쪽을 선택 |
| 지원 동작 | `READ`/`WRITE`/`REGISTER`/`EXTEND`/`REPLACE`/`INTERCEPT`/`TRANSFORM`/`MIGRATE`/`INSPECT` (설계서 §5.4) |
| 안정성 등급 | `STABLE`/`PREVIEW`/`VERSION_BOUND`/`INTERNAL`/`UNSAFE` — JavaDoc에 노출 |
| 실행 환경 | 공통/클라이언트/서버 |
| 스레드 규칙 | 메인(게임) 스레드 전용 / 병렬 가능 / 비동기 — 명시적으로 구분 |
| 호출 시점 | 어떤 생명주기 단계에서 허용되는가. 잘못된 단계 호출은 원인 있는 오류 |
| 실패 조건 | 잘못된 식별자, 중복 등록, 늦은 등록 등 → 오류 코드 + 메시지 |
| 성능 영향 | 핫 경로 여부, 할당, 가상 호출 비용 |
| 호환성 | 지원 Minecraft 버전 범위, 기능 권한 ID(설계서 §5.4.1) |

## 설계 규칙

- **같은 개념 = 같은 동사.** 등록을 `register`/`add`/`create`/`install`로 제각각 부르지 않는다. 생성·등록·변경·조회 각각의 동사를 정하고 전 영역에서 통일한다. 정하기 전에 기존 API에서 쓰는 동사를 검색한다.
- 모든 API에 빌더를 강제하지 않는다. 동작 의미에 맞는 형태를 고른다.
- 식별자는 네임스페이스 + 로컬 ID 값 객체.
- 일반 공개 API에 Minecraft 내부 타입을 노출하지 않는다. 내부 접근은 `GameVersionAdapter`/`InternalSymbolResolver` 뒤의 facade로(설계서 §5.5). 지원하지 않는 기능은 조용히 무시하지 말고 `unsupported(reason)` 같은 명확한 결과를 반환.
- 교체 가능한 시스템은 계약을 갖는다: 시스템 ID, 소유 범위, 기본 구현, 생명주기, 의존 시스템, 교체 가능/금지 지점, 스레드 규칙, 데이터 소유권, 오류·복구, 버전 정책, 테스트 더블(설계서 §4.3, §5.6). 교체와 확장을 구분하고, 충돌 시 자동 추측 대신 진단(§4.4).
- 저장 형식·네트워크 프로토콜은 스키마/프로토콜 버전과 마이그레이션 정책을 가진다.
- 내부 구현에 의존하는 고급 API는 지원 버전, 대상 클래스/메서드, 매핑 기준, 우선순위, 사전조건, 충돌 규칙, 실패 동작을 선언하게 한다 → `poly-bytecode-and-internals`.

## 완료 기준 (설계서 §5.9)

- [ ] 공개 계약 + 안정성 등급 + JavaDoc(목적, 입력, 결과, 실패, 스레드, 버전)
- [ ] 정상 경로·오류 경로 단위 테스트 또는 계약 테스트 (실행 결과 포함)
- [ ] 짧고 실제적인 예제 — 컴파일되는 샘플이거나, 컴파일 불가 개념 예제임을 명시
- [ ] Minecraft 버전별 지원 매트릭스, 변경 시 마이그레이션 기록
