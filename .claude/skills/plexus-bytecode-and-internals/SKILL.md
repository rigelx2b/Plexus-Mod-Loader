---
name: plexus-bytecode-and-internals
description: Plexus 모드 로더에서 Minecraft 내부 클래스·필드·메서드에 접근하거나(이름·descriptor를 javap로 확인하는 일 포함), 클래스/메서드 바이트코드 변환(TransformRuleDefinition, ASM, 내장 변환 규칙, call-site 변경, 접근 확대, final 해제, Mixin·access widener·class tweaker·access transformer 적용)을 설계·구현·리뷰하거나, 변환 충돌·VerifyError·NoSuchMethodError·IllegalAccessError·재귀 클래스 로딩·descriptor 불일치·변환 캐시 문제를 다룰 때 사용한다. 게임 클래스로더나 새 Minecraft 버전에서 깨진 변환을 고칠 때도 쓴다.
---

# Plexus 모드 로더 바이트코드 변환과 내부 접근

**공통 기준:** `plexus-architecture-and-code-style`.

## 개요

바이트코드 변환은 최후의 수단이다(설계서 §12.1, §5.1 Level 4). 변환은 결정론적이고, 추적 가능하고, 실패가 드러나야 한다. "조용히 원본으로 계속 실행"은 금지다.

관련 결정: 게임 클래스로더 ADR-0003, 변환 엔진 ADR-0004, 캐시와 모드 변환 ADR-0007, 순서·call-site·접근 ADR-0013, Fabric class tweaker ADR-0018, 난독화 버전 ADR-0019, Mixin ADR-0020, Forge 바이너리 패치 ADR-0021.

## 코드 위치

- 규칙 선언: `plexus-transform-api`의 `TransformRuleDefinition`, 오류 코드 `TransformProblemCode`(`PLEXUS-TRANSFORM-*`), 패키지 `dev.plexusmodloader.internal.transform`
- 실행: `plexus-transform-engine`(ASM). 모드는 ASM에 직접 의존하지 않는다
- 버전별 내장 규칙: `plexus-version-adapter-v<id>`의 어댑터(예: `Minecraft26_2Adapter`)가 제공하고, 실제 게임 jar에 적용되는지는 `plexus-game-v<id>`의 `BuiltInRulesTest`가 검사한다. 규칙을 고치면 지원 버전 모두에 반영한다
- 다른 로더 변환: Fabric Mixin·class tweaker는 `plexus-bridge-fabric`, Forge 쪽은 `plexus-bridge-forge`의 `ModLoaderBridge.classTransformer` 단계
- 예제와 픽스처: `examples/transform-demo-mod`, `test-mods/transform-conflict`(충돌 시 양쪽 거부, `PLEXUS-TRANSFORM-004`)

## 먼저 덜 취약한 수단을 검토

1. 공식 Plexus 모드 로더 API / 이벤트 / 시스템 교체 계약(`SystemProvider`)
2. 게임 계층(`plexus-game-v<id>`)의 facade, 인터페이스 위임
3. `MethodHandle`/`VarHandle`/명시적 accessor (직접 reflection은 `INTERNAL`/`UNSAFE`)
4. 바이트코드 변환 — 필요한 영역에만

선택 이유를 변경 설명에 적는다.

## 대상 확인 — 추측 금지

대상 owner·이름·descriptor·접근 제어자는 **실제 jar에서** 확인한다(AGENTS.md 원칙 6).

```powershell
$env:JAVA_HOME="C:\Program Files\Java\jdk-25.0.3"
& "$env:JAVA_HOME\bin\javap.exe" -p -c -classpath <게임 jar> net.minecraft.server.MinecraftServer
```

게임 jar는 `prepareMinecraftServer`/`prepareMinecraftClient`가 Gradle 캐시(`~/.gradle/caches/plexus-minecraft`)에 준비한다. 26.1과 26.2는 서로 다를 수 있으니 버전마다 확인한다. Minecraft jar나 그 일부를 저장소에 커밋하지 않는다.

## 변환 규칙이 선언할 것 (설계서 §5.7, §12.3)

- 변환 ID, 제공 모드 ID, 대상 Minecraft 버전 범위
- 대상 클래스(owner), 멤버 이름, **descriptor**, 기대 접근 제어자
- 적용 위치, 변환 종류, 바이트코드 사전조건·사후조건
- 우선순위, 선행 의존, 충돌 정책, 중복 적용 방지
- 실패 정책과 오류 코드

descriptor가 다르거나 오버로드가 추가돼 정확히 해석되지 않으면 **비슷한 대상을 고르지 말고 실패**한다(설계서 §5.5).

## 실행 규칙

- 게임 클래스가 로드되기 **전에** 모든 변환을 모아 계획을 확정한다(`ClassTransformPlanner` → 실행). 이미 정의된 클래스의 구조를 바꿀 수 있다고 가정하지 않는다.
- 변환 중 대상 클래스나 변환 대상 계열을 재귀적으로 로드하지 않는다. `COMPUTE_FRAMES`가 공통 상위 타입을 찾느라 클래스를 로드하는 것도 포함한다.
- 입력 바이트 배열을 바꾸지 않고 새 결과를 반환한다.
- 진단: 변환 전/후 해시, 적용 규칙과 순서, 적용 모드, 실패 원인. 개발 모드 클래스 덤프는 별도 디렉터리.
- 변환 캐시 키에 Minecraft·Java·Plexus 모드 로더·모드·규칙 버전을 모두 넣는다(ADR-0007).

## 실패 정책

| 상황 | 동작 |
|---|---|
| 핵심 게임 시스템 변환 실패, 월드 손상 가능 | 시작 중단 + 진단 |
| 특정 모드 기능에 필요한 변환 실패 | 그 모드/기능 비활성화 + 이유 출력 |
| 사전조건 불일치 | 변환하지 않음 + 구체 오류 |

어느 경우든 실패를 성공처럼 기록하지 않는다.

## 경계

- 버전별 내부 코드는 `dev.plexusmodloader.game.version.*`/`game.layer.*` 밖으로 누출하지 않는다.
- Minecraft 업데이트는 자동 호환이 아니다. 새 버전에서는 내장 규칙과 게임 계층이 쓰는 멤버를 다시 검증한다(핫픽스 허용 조건: ADR-0011 4항).
- Minecraft나 다른 로더의 코드를 복사하지 않는다(예: ModLauncher는 LGPL — 공개 API 계약만 따라 새로 쓴다, ADR-0021).

## 완료 조건

- [ ] 단위 테스트: 정상 변환, 대상 누락, descriptor 변경, 사전조건 불일치, 순서 충돌(설계서 §15.2)
- [ ] 결과 검증: 바이트코드 verifier 통과, 전후 diff 확인
- [ ] 지원 버전마다 통합 테스트(`worldCreateSaveTest`, `serverBootSmokeTest`, 필요하면 클라이언트) — 실행 못 했으면 미실행으로 보고
