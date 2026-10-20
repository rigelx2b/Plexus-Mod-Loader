# transform-demo-mod

## 이 모듈이 하는 일
`poly.mod.json`의 `transforms`만으로 Minecraft 26.2의 `LevelStorageSource.getName()` 반환값을 `"Anvil"`에서 `"Anvil (PolyLoader transform demo)"`로 바꿉니다. Java 코드는 없습니다.

## 무엇을 소유하는가
`poly.mod.json`(규칙 `transform_demo_mod:storage_format_name`)

## 무엇을 하지 않는가
게임 진행에 영향을 주지 않습니다. 저장 형식 이름은 표시용 문자열이며, 월드 데이터 형식은 바뀌지 않습니다.

## 의존성
없음. 권한 `internal.bytecode.transform`을 선언합니다.

## 주요 진입점
없음(선언형 규칙만 있음)

## 빌드·테스트
```powershell
.\gradlew.bat :poly-bootstrap:worldCreateSaveTest
```

게임 테스트 서버 로그에서 `Transformed net/minecraft/world/level/storage/LevelStorageSource with [transform_demo_mod:storage_format_name]`를 확인합니다. 두 번째 실행부터는 `from cache`가 붙습니다.

## 대표 흐름
메타데이터 검증(권한·이름 공간·동작) → `ModTransformRules`가 엔진 규칙으로 변환 → 계획 단계에서 실제 바이트코드와 대조 → 클래스 로드 시 적용, 또는 캐시에서 재사용

## 알려진 제한
대상 메서드 본문이 `LDC "Anvil"; ARETURN`과 다르면 규칙은 비활성화됩니다(`disable_rule`).
