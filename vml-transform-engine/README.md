# vml-transform-engine

## 이 모듈이 하는 일
게임 시작 전에 변환 규칙을 실제 바이트코드와 대조해 계획을 확정하고, 클래스를 로드할 때 그 계획을 적용합니다.

## 무엇을 소유하는가
`dev.voidmodloader.internal.transform.engine`(`ClassTransformPlanner`, `TransformPlan`, `ClassTransformExecutor`, `TransformReportEntry`, `TransformCache`, `TransformCacheKey`, `DirectoryTransformCache`)

## 무엇을 하지 않는가
클래스로더를 만들지 않습니다. 어떤 클래스를 변환할지도 결정하지 않습니다(규칙은 어댑터가 제공).

## 의존성
`vml-transform-api`(api), ASM 9.11.1(asm, asm-tree, asm-util)

## 주요 진입점
`new ClassTransformPlanner().plan(rules, gameVersion, side, classBytes)` → `new ClassTransformExecutor(plan, dumpDir, listener).transform(name, bytes)`

## 빌드·테스트
```powershell
.\gradlew.bat :vml-transform-engine:check
```

`ClassTransformPlannerTest` 13개가 다루는 경우: 정상 변환, 정적 훅 호출로 교체, descriptor 불일치, 클래스 누락, 사전조건 불일치, 충돌, 중복 ID, 버전 불일치, 다른 측(side), ABORT 정책, 계획 후 바이트 변경, 덤프

## 대표 흐름
계획 단계에서는 ID 중복 → 버전 → 같은 메서드 충돌 → 클래스 존재 → name+descriptor → 사전조건 순으로 검사하고 통과한 규칙만 승인합니다. 클래스를 로드할 때는 사전조건을 다시 확인하고 적용한 뒤, `CheckClassAdapter`로 검증하고 전후 SHA-256을 보고합니다.

## 알려진 제한
프레임을 다시 계산하지 않으므로, 스택 모양을 바꾸는 동작을 추가할 때는 ADR-0004의 결정을 다시 검토해야 합니다. 캐시 크기 상한과 오래된 항목 정리는 아직 없습니다. `TransformCacheTest` 7개가 적중, 무효화, 손상 감지를 검증합니다.
