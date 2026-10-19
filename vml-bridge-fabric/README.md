# vml-bridge-fabric

## 이 모듈이 하는 일
`fabric.mod.json`을 분석하고, 엔트리포인트만 쓰는 Fabric 모드의 `main`/`client`/`server` 엔트리포인트를 호출합니다.

## 무엇을 소유하는가
`dev.voidmodloader.compat.fabric.FabricBridge`

## 무엇을 하지 않는가
Fabric Loader를 시작하지 않습니다. Mixin, class tweaker, 중첩 jar, Fabric API는 제공하지 않고 진단합니다.

## 의존성
`vml-bridge-api`, Gson, `net.fabricmc:fabric-loader`(비전이, `net.fabricmc.api` 인터페이스용)

## 빌드·테스트
```powershell
.\gradlew.bat :vml-bridge-fabric:check
```

## 대표 흐름
검색 단계에서 메타데이터 파일 종류로 브리지를 고릅니다. `assess` 결과가 `BLOCKED`면 기능별 진단을 출력하고, 로드할 수 있으면 게임 클래스로더에 추가한 뒤 엔트리포인트를 호출합니다.

## 알려진 제한
[ADR-0009](../docs/adr/0009-loader-bridges.md)를 보세요.
