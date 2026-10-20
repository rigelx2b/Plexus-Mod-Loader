# poly-transform-api

## 이 모듈이 하는 일
클래스 변환 규칙을 데이터로 선언하는 타입과 변환 오류 코드를 정의합니다(INTERNAL).

## 무엇을 소유하는가
`dev.polyloader.internal.transform` 패키지

## 무엇을 하지 않는가
바이트코드를 직접 읽거나 쓰지 않습니다(그것은 `poly-transform-engine`). ASM 타입을 노출하지 않습니다.

## 의존성
`poly-runtime-api`(api)

## 주요 진입점
`TransformRuleDefinition`, `MethodTarget`, `MethodTransformAction`(sealed), `ReplaceReturnedStringConstant`, `TransformFailurePolicy`, `TransformProblemCode`

## 빌드·테스트
```powershell
.\gradlew.bat :poly-transform-api:check
```

동작 검증은 `poly-transform-engine` 테스트가 담당합니다.

## 대표 흐름
버전 어댑터가 규칙을 선언하고, 엔진이 계획을 세워 적용합니다. 문제는 `TransformProblem`으로 보고합니다.

## 알려진 제한
동작은 `ReplaceReturnedStringConstant`와 `ReplaceConstantReturnWithStaticCall` 두 가지입니다. 모드가 규칙을 선언하는 경로는 아직 없습니다(ADR-0004).
