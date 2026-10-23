# poly-bridge-fabric

## 이 모듈이 하는 일
Fabric 모드를 Fabric Loader에서와 같은 방식으로 실행합니다([ADR-0020](../docs/adr/0020-fabric-mixin-and-runtime-fidelity.md)).

- `fabric.mod.json`을 분석합니다. `depends`·`recommends`·`suggests`·`breaks`·`conflicts`·`provides`는 Fabric Loader의 버전 해석기(`VersionPredicate`)로 해석해 보고하고, 형식이 틀린 값은 예외 대신 `POLY-COMPAT-100`으로 보고합니다.
- Fabric Loader의 공개 API를 제공합니다(`FabricLoader.getInstance()`, ADR-0016).
- `accessWidener`가 가리키는 class tweaker를 Fabric Loader 0.19.5와 같은 문법으로 읽습니다(`ClassTweakerFile`). 접근 줄은 접근 확대로 바꾸고(ADR-0018), `inject-interface` 줄은 인터페이스 주입으로 적용합니다.
- 게임 클래스로더에 Fabric 변환 단계(`FabricClassTransformer`)를 설치합니다. 순서는 Fabric Loader와 같습니다: 환경 제거(`EnvironmentStripper`) → 인터페이스 주입(`InterfaceInjector`) → Mixin.
- Mixin 0.8.7(FabricMC 0.17.4)과 MixinExtras 0.5.5를 시작합니다(`FabricMixinBootstrap`, `PolyMixinService`).
- 진입점(`preLaunch`, `main`, `client`, `server`)을 Fabric Loader와 같은 때에 호출합니다. `preLaunch`는 Mixin 준비 직후, 나머지는 Minecraft 안의 초기화 지점에서 호출합니다.

## 무엇을 소유하는가
- `dev.polymodloader.compat.fabric`: `FabricBridge`, `ClassTweakerFile`, `InterfaceInjector`, `EnvironmentStripper`, `FabricClassTransformer`
- `dev.polymodloader.compat.fabric.mixin`: `FabricMixinBootstrap`, `PolyMixinService`, `MixinConfigEntry`, `MixinSupertypes`, `MixinCompatibility`, 호스트 로더(Forge)가 패치한 게임에 맞추는 `HostPatchAdjustments`(`HostAddedMembers`, `HostRenamedLocals`)
- `dev.polymodloader.compat.fabric.loader`: `FabricLoaderRuntime`, `OfficialMappingResolver`
- Fabric Loader 내부 클래스 대체본 `net.fabricmc.loader.impl.FabricLoaderImpl`, `net.fabricmc.loader.impl.util.DefaultLanguageAdapter`

## 무엇을 하지 않는가
- Fabric Loader 자체(Knot)는 시작하지 않습니다. 게임 클래스는 Poly 모드 로더 게임 클래스로더가 정의합니다.
- class tweaker의 `official`이 아닌 이름 공간은 막습니다(`126`). `extend-enum`은 Fabric Loader처럼 빈 enum 상수를 더합니다(`EnumExtender`).
- Fabric Loader 내부 클래스(`net.fabricmc.loader.impl.*` 중 대체본이 없는 것)는 제공하지 않습니다. 이것을 쓰는 모드는 링크 검사가 막습니다(`111`). `FabricLoader.getGameInstance()`는 버전 어댑터가 알려 주는 게임 객체를 돌려줍니다(클라이언트는 `Minecraft`, 서버는 `runServer`가 시작된 서버).
- 의존성의 최종 판정, 링크 검사, 중첩 jar 풀기, 진입점 호출 시점의 결정은 런타임(`poly-runtime-impl`)과 버전 어댑터가 합니다.

## 의존성
- `poly-bridge-api`, Gson, SLF4J
- Mixin(`net.fabricmc:sponge-mixin`, MIT), MixinExtras(`mixinextras-common`, MIT), ASM
- `net.fabricmc:fabric-loader`(Apache-2.0)는 컴파일에만 씁니다. 공개 API 클래스와 `LICENSE_fabric-loader`만 이 jar에 담습니다.
- Fabric Loader 소스를 옮긴 파일은 머리에 출처를 적었습니다(`THIRD_PARTY_NOTICES.md`).

## 빌드·테스트
```powershell
.\gradlew.bat :poly-bridge-fabric:check
.\gradlew.bat :poly-bootstrap:fabricMixin           # Mixin·MixinExtras·인터페이스 주입을 실제 26.2 서버에서
.\gradlew.bat :poly-bootstrap:compatibilityCorpus   # 실제 인기 모드 (네트워크 필요)
```

## 대표 흐름
1. 검색 단계에서 `assess`가 메타데이터, Mixin 설정, class tweaker를 판정합니다.
2. 런타임이 로드할 모드를 정하고 게임 클래스로더를 만듭니다.
3. `prepareLaunch`가 Fabric Loader API를 붙입니다.
4. `classTransformer`가 환경 제거·인터페이스 주입·Mixin 단계를 설치합니다.
5. `beforeGame`이 `preLaunch`를 호출합니다.
6. 게임이 초기화 지점에 이르면 런타임이 `invokeEntrypoint`로 `main`과 `client`/`server`를 호출합니다.

## 알려진 제한
[ADR-0020](../docs/adr/0020-fabric-mixin-and-runtime-fidelity.md)의 "결과와 위험"과 [호환성 문서](../docs/COMPATIBILITY.md)를 보세요.
