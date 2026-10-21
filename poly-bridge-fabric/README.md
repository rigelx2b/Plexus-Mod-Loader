# poly-bridge-fabric

## 이 모듈이 하는 일
`fabric.mod.json`을 분석하고, 엔트리포인트만 쓰는 Fabric 모드의 `main`/`client`/`server` 엔트리포인트를 호출합니다. `depends`·`recommends`·`suggests`·`breaks`·`conflicts`·`provides`를 Fabric Loader의 버전 해석기(`VersionPredicate`)로 해석해 보고합니다. 형식이 틀린 값은 예외 대신 `POLY-COMPAT-100`으로 보고합니다. `accessWidener`가 가리키는 class tweaker를 Fabric Loader 0.19.5와 같은 문법으로 읽어(`ClassTweakerFile`) 접근 줄을 접근 확대로 바꿉니다([ADR-0018](../docs/adr/0018-fabric-class-tweakers.md)).

## 무엇을 소유하는가
`dev.polyloader.compat.fabric.FabricBridge`, `dev.polyloader.compat.fabric.ClassTweakerFile`

## 무엇을 하지 않는가
Fabric Loader를 시작하지 않습니다. 대신 Fabric Loader의 공개 API를 `dev.polyloader.compat.fabric.loader.FabricLoaderRuntime`으로 제공합니다(ADR-0016). Mixin, class tweaker의 `inject-interface`·`extend-enum`(`POLY-COMPAT-127`), `official`이 아닌 이름 공간(`126`), `getGameInstance`·`getMappingResolver`는 제공하지 않고 진단합니다. 접근 확대 대상이 게임에 있는지는 런타임의 링크 검사가 확인합니다(`128`). 중첩 jar(`jars`)는 목록만 보고하고, 런타임이 풀어서 각각 판정합니다(ADR-0015). 의존성의 최종 판정과 링크 검사는 런타임(`dev.polyloader.runtime.compat`)이 합니다.

## 의존성
`poly-bridge-api`, Gson. `net.fabricmc:fabric-loader`는 컴파일에만 쓰고, 공개 API 클래스(Apache-2.0, `LICENSE_fabric-loader` 포함)만 이 jar에 담습니다

## 빌드·테스트
```powershell
.\gradlew.bat :poly-bridge-fabric:check
```

## 대표 흐름
검색 단계에서 메타데이터 파일 종류로 브리지를 고릅니다. `assess` 결과가 `BLOCKED`면 기능별 진단을 출력하고, 로드할 수 있으면 게임 클래스로더에 추가한 뒤 엔트리포인트를 호출합니다.

## 알려진 제한
[ADR-0009](../docs/adr/0009-loader-bridges.md), [ADR-0014](../docs/adr/0014-cross-loader-dependencies-and-link-check.md)를 보세요.
