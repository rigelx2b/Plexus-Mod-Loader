# poly-fabric-api-neoforge-v26_2 — NeoForge 26.2용 Fabric API 호스트 모듈

Poly Mod Loader의 Mixin 브리지로도 NeoForge 옆에서 원래대로 실행할 수 없는 Fabric API 모듈을 위해, `NeoForge 26.2.0.93`의 훅 위에서 동작하는 자체 Fabric API 구현체("호스트 모듈", `ADR-0031`)를 빌드합니다.

## 이 모듈이 하는 일
- `NeoForge 26.2.0.93`의 훅 위에서 Poly Mod Loader 자체의 Fabric API 모듈("호스트 모듈", `ADR-0031`)을 빌드합니다.
- Poly Mod Loader의 Mixin 브리지로도 NeoForge 옆에서 원래대로 실행할 수 없는 모듈을 대체합니다.
- 현재는 Fabric API `0.161.0+26.2`의 `fabric-block-api-v1` `3.1.0`과 동일한 공개 API를 갖는 `fabric-block-api-v1`(`3.1.0+poly.neoforge.26.2`) 하나를 포함합니다.
- 소스는 Sinytra Forgified Fabric API(https://github.com/Sinytra/ForgifiedFabricAPI, 브랜치 `26.2.x`, 커밋 `40f8ce0`)의 `fabric-block-api-v1`입니다. 이는 Fabric API(`FabricMC`, https://github.com/FabricMC/fabric) 모듈에 NeoForge 전용 변경을 적용한 것입니다.
- 변경 사항은 `Block`/`BlockState` 대신 NeoForge의 `IBlockExtension` 및 `IBlockStateExtension` 대상 Mixin, Fabric과 NeoForge 마법 부여 위력 간의 `EnchantmentPowerBridge`, NeoForge `FluidInteractionRegistry.canInteract` 대상 `LiquidBlockMixin`, NeoForge `EventHooks.onEnchantmentLevelSet` 대상 `EnchantmentMenuMixin`입니다.
- Poly Mod Loader는 코드 서식만 다시 정리했습니다.
- 각 파일의 헤더에 소스 파일과 커밋이 명시되어 있습니다.
- 라이선스는 `Apache License 2.0`이며, jar는 `LICENSE_fabric-api`를 담습니다(두 프로젝트의 텍스트가 같으며 `NOTICE` 파일은 없음).

## 무엇을 소유하는가
- Fabric 모드 jar: `fabric.mod.json`, Mixin 설정 `fabric-block-api-v1.mixins.json`, 클래스 트위커 `fabric-block-api-v1.classtweaker`를 포함합니다.
- `fabric.mod.json`의 `custom` 필드 `polymodloader:host-module` (`host` `neoforge`, `minecraft` `26.2`, `replaces` `3.1.0`).
- NeoForge 훅에 맞춘 `fabric-block-api-v1` 구현 소스 코드: `net.fabricmc.fabric.api.block.v1.*`, `net.fabricmc.fabric.impl.block.EnchantmentPowerBridge`, `net.fabricmc.fabric.mixin.block.*`.
- Gradle 빌드 작업 `installNeoForgeServer`, `hostModuleIndex`, `hostModuleResources`.
- 빌드 산출물 jar(`META-INF/polymodloader/host-modules/neoforge-26.2.0.93/` 아래)와 색인 파일 `META-INF/polymodloader/host-modules.properties`(`neoforge-26.2.0.93.fabric-block-api-v1` 키).
- `poly-bridge-fabric`에 산출물을 전달하는 소모성 구성 `hostModuleElements`.

## 무엇을 하지 않는가
- NeoForge가 없거나 다른 NeoForge 릴리스에서는 아무것도 하지 않습니다.
- `MinecraftForge`를 위한 것이 아닙니다.
- Forgified Fabric API를 다운로드하거나 요구하지 않습니다.
- 브리지로 이미 실행되는 모듈은 다시 구현하지 않습니다.
- Poly Mod Loader의 클래스 경로에 jar를 직접 올리지 않습니다.

## 의존성
- Minecraft `26.2` (`poly.minecraft-compile`, 모듈의 `gradle.properties`에서 `polyCompileMinecraft=26.2`로 고정).
- NeoForge의 패치된 서버 jar: `installNeoForgeServer` 작업(`NeoForgeServerInstallTask`)이 `NeoForge 26.2.0.93` 자체 설치 프로그램(SHA-1 검사)을 `~/.gradle/caches/poly-neoforge/26.2.0.93/server`에 실행(첫 사용 시 네트워크 필요)하여 생성되는 `libraries/net/neoforged/minecraft-server-patched/26.2.0.93/minecraft-server-patched-26.2.0.93.jar`를 바닐라 jar 앞에 컴파일 클래스 경로로 둡니다.
- 기타 `compileOnly` 입력: NeoForge universal jar, Fabric Loader, Mixin, MixinExtras, `fabric-api-base` `2.0.4+ece063239e`, `jspecify`.

## 주요 진입점
- `fabric-block-api-v1` 공개 API 진입점: `net.fabricmc.fabric.api.block.v1` 패키지의 `BlockFunctionalityTags`, `FabricBlock`, `FabricBlockState`, `FluidFlowEvents`.
- 내부 훅 브리지: `EnchantmentPowerBridge`.
- 패키징 및 색인 진입점: `hostModuleResources` 작업, 색인 파일 `META-INF/polymodloader/host-modules.properties` (키: `neoforge-26.2.0.93.fabric-block-api-v1`).

## 빌드·테스트
```powershell
.\gradlew.bat :poly-fabric-api-neoforge-v26_2:jar
.\gradlew.bat :poly-bootstrap:neoForgeFabricApiGameTest
.\gradlew.bat :poly-bootstrap:corpusFabricNeoForge
```
- `.\gradlew.bat :poly-fabric-api-neoforge-v26_2:jar`: 호스트 모듈 jar를 빌드합니다.
- `.\gradlew.bat :poly-bootstrap:neoForgeFabricApiGameTest`: `fabric_api_events` 테스트 모드가 `FabricBlockState.getAppearance(minecraft:stone) = minecraft:stone`과 `FabricBlockState.getProvidedEnchantmentPower(minecraft:bookshelf) = 1.0`을 출력하는지 확인합니다. 이는 Fabric 단독 실행인 `fabricApiGameTest` 및 `forgeFabricApiGameTest`와 동일한 출력입니다.
- `.\gradlew.bat :poly-bootstrap:corpusFabricNeoForge`: 실제 모드 묶음의 Fabric 모드를 NeoForge 옆에서 실행하여 검증합니다.
- `poly-runtime-impl`의 단위 테스트 `HostModulesTest`로 대체 로직을 검증합니다.

## 대표 흐름
1. `hostModuleResources` 작업이 jar를 `META-INF/polymodloader/host-modules/neoforge-26.2.0.93/`에 배치하고 `META-INF/polymodloader/host-modules.properties` 색인을 작성합니다. 소모성 구성 `hostModuleElements`가 이를 `poly-bridge-fabric`에 전달하여 해당 jar에만 포함합니다.
2. 런타임(`poly-runtime-impl`)에서 `NeoForge 26.2.0.93`이 호스트일 때, `HostPatchCheck`가 원래 모듈을 먼저 `POLY-COMPAT-224`로 표시합니다.
3. `HostModules.replaceLeftOut`이 해당 호스트 릴리스용으로 색인된 호스트 모듈을 추출하고, 일반 모드 파일처럼 평가하여 원래 모듈 자리에 넣은 뒤 교체 내역을 로그에 남깁니다.
4. 교체된 결과에 대해 `HostPatchCheck`를 다시 실행하여 호스트 모듈 역시 패치에 맞는지 확인합니다.
5. 링크 검증(`ModLinkVerifier`) 단계에서 바닐라 jar보다 먼저 호스트의 패치된 게임 및 로더 jar를 읽어 링크를 검증합니다.

## 알려진 제한
- `NeoForge 26.2.0.93` 전용으로만 빌드되었습니다.
- 새로운 NeoForge 릴리스가 나오면 다시 빌드하고 검증해야 합니다.
- 이후 모듈의 클라이언트 전용 부분(예: 아이템 툴팁)에는 NeoForge의 패치된 클라이언트 jar가 필요하지만, 현재 빌드는 이를 설치하지 않습니다.
- `3.1.0`보다 최신 버전의 `fabric-block-api-v1`을 요구하는 Fabric 모드는 일반 버전 검사에서 처리됩니다.
