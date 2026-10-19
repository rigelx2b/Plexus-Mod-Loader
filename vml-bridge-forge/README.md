# vml-bridge-forge

## 이 모듈이 하는 일
`META-INF/neoforge.mods.toml`과 `META-INF/mods.toml`을 분석해 필요한 FML 기능을 진단합니다.

## 무엇을 소유하는가
`dev.voidmodloader.compat.forge`(`NeoForgeBridge`, `MinecraftForgeBridge`)

## 무엇을 하지 않는가
FML 모드를 로드하지 않습니다(항상 `BLOCKED`).

## 의존성
`vml-bridge-api`, tomlj

## 빌드·테스트
```powershell
.\gradlew.bat :vml-bridge-forge:check
```

## 대표 흐름
검색 단계에서 메타데이터 파일 종류로 브리지를 고릅니다. `assess` 결과가 `BLOCKED`면 기능별 진단을 출력하고, 로드할 수 있으면 게임 클래스로더에 추가한 뒤 엔트리포인트를 호출합니다.

## 알려진 제한
[ADR-0009](../docs/adr/0009-loader-bridges.md)를 보세요.
