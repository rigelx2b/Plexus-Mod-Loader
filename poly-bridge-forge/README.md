# poly-bridge-forge

## 이 모듈이 하는 일
`META-INF/neoforge.mods.toml`과 `META-INF/mods.toml`을 분석해 필요한 FML 기능을 진단합니다. jar에 든 모든 `[[mods]]` ID를 보고해, 그 ID가 필요한 다른 로더의 모드가 "설치됐지만 차단됨" 이유를 받게 합니다. 형식이 틀린 값은 예외 대신 `POLY-COMPAT-200`으로 보고합니다.

## 무엇을 소유하는가
- `dev.polyloader.compat.forge`(`NeoForgeBridge`, `MinecraftForgeBridge`)
- Forge 바이너리 패치 적용(`ForgePatchSet`, `ForgeBinaryPatch`). Forge 설치 프로그램의 `data/<side>.lzma`를 바닐라 jar에 적용해 Forge가 만드는 것과 같은 jar를 만듭니다([ADR-0021](../docs/adr/0021-forge-on-polyloader.md) 제안, G2). 아직 런타임은 이것을 쓰지 않습니다.

## 무엇을 하지 않는가
FML 모드를 로드하지 않습니다(항상 `BLOCKED`).

## 의존성
`poly-bridge-api`, tomlj, XZ for Java(LZMA)

## 빌드·테스트
```powershell
.\gradlew.bat :poly-bridge-forge:check
```

## 대표 흐름
검색 단계에서 메타데이터 파일 종류로 브리지를 고릅니다. `assess` 결과가 `BLOCKED`면 기능별 진단을 출력하고, 로드할 수 있으면 게임 클래스로더에 추가한 뒤 엔트리포인트를 호출합니다.

## 알려진 제한
[ADR-0009](../docs/adr/0009-loader-bridges.md)를 보세요.
