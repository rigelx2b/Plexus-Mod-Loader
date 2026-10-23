# poly-bridge-forge

## 이 모듈이 하는 일
- `META-INF/neoforge.mods.toml`과 `META-INF/mods.toml`을 분석해 필요한 FML 기능을 진단합니다. jar에 든 모든 `[[mods]]` ID를 보고해, 그 ID가 필요한 다른 로더의 모드가 "설치됐지만 차단됨" 이유를 받게 합니다. 형식이 틀린 값은 예외 대신 `POLY-COMPAT-200`으로 보고합니다.
- MinecraftForge를 Poly 모드 로더 게임 클래스로더 위에서 실행합니다([ADR-0021](../docs/adr/0021-forge-on-polyloader.md), 제안). Forge 모드가 있거나 `-Dpoly.forge=always`일 때 `MinecraftForgeBridge.gameHost`가 `ForgeGameHost`를 돌려줍니다.
  1. `ForgeInstallation`: Forge 설치 프로그램(SHA-1 고정, `forge-releases.properties`)과 그 `version.json`의 라이브러리를 SHA-1로 확인해 `.poly/forge/<버전>/`에 받고, 바닐라 jar에 Forge 바이너리 패치를 적용합니다(`ForgePatchSet`, G2).
  2. `ForgeBootModules`: Forge 라이브러리를 FML의 BOOT 레이어 모듈로 게임 클래스로더에 정의합니다. Poly 모드 로더 클래스 경로에 이미 있는 라이브러리는 나누어 쓰고, `cpw.mods.modlauncher`는 ModLauncher의 API와 Poly 모드 로더의 구현(`forge-host.jar`)으로 만듭니다.
  3. FML이 보는 Forge 모드는 Poly 모드 로더가 찾은 것뿐입니다. 그 jar를 게임 클래스로더의 리소스로 두어 FML의 `ClasspathLocator`가 찾게 하고, FML의 mods 폴더 검색(`ModsFolderLocator`)은 BOOT 레이어에서 뺍니다. 같은 폴더의 Fabric·Poly 모드 때문에 FML이 멈추지 않습니다.
  4. `PolyModLauncher`(`src/forgeHost`, `forge-host.jar`로 묶임): ModLauncher의 서비스 계약을 구현합니다. FML의 서비스를 ModLauncher 순서대로 부르고, SERVICE·PLUGIN·GAME 레이어를 게임 클래스로더에 정의하고, 실행 플러그인을 변환 단계로 설치하고, Forge의 실행 핸들러로 게임을 시작합니다. 게임 테스트 서버는 `GameTestLaunchHandler`(`polymodloader_server_gametest`)로 시작합니다.
  5. 서로의 모드 목록([ADR-0025](../docs/adr/0025-foreign-mods-in-host-mod-list.md)): FML이 실행하는 모드를 `GameHost.mods()`로 다른 로더에 알립니다(Fabric Loader의 `isModLoaded`). 반대로 Poly Mod와 다른 로더의 모드(`GameHost.otherMods`, `ForeignModIndex`)는 FML의 `ModList.getModFileById`·`isLoaded`가 FML의 답이 없을 때 답합니다. `ForgeModListPatch`가 `ModList`의 두 메서드를 검사한 형태일 때만 바꾸고(아니면 `POLY-COMPAT-211`), `forge-host.jar`의 `ForeignModList`가 forgespi 보기(`IModFileInfo`·`IModInfo`·`IModFile`)를 줍니다. `fmlcore`는 변환하지 않는 PLUGIN 레이어에 있으므로 레이어 모듈을 읽을 때 패치합니다(`PatchedClassReference`, night-config 패치와 같음).
  6. NeoForge([ADR-0026](../docs/adr/0026-neoforge-on-poly-mod-loader.md), 실험, `-Dpoly.neoforge=on`): `NeoForgeInstallation`이 NeoForge 설치 프로그램과 라이브러리를 받고 `NeoForgePatchBundle`로 패치된 게임 jar를 FML의 라이브러리 폴더 구조에 만듭니다. `NeoForgeGameHost`가 로더 라이브러리를 자동 모듈 레이어로 게임 클래스로더에 정의하고, `NeoForgeLoaderPatch`로 `FMLLoader`의 두 호출(게임 레이어 만들기, mods 폴더 검색)을 검사한 형태일 때만 `neoforge-host.jar`(`src/neoForgeHost`)의 `PolyFml`로 바꾼 뒤, FML 자신의 `FMLLoader.create`를 실행합니다. 게임 레이어는 게임 클래스로더가 정의하고, FML의 `ClassProcessor`는 브리지 변환 단계에서 돕니다(`PolyTransformingClassLoader`; 처리기가 만드는 클래스는 `generate`). FML의 플러그인 라이브러리 체인은 게임 클래스로더의 대체 로더가 됩니다(`addFallback`). FML이 거부할 모드는 `NeoForgeModRequirements`가 FML 시작 전에 빼고(`POLY-COMPAT-217`), FML이 실행하는 모드는 `GameHost.mods()`로 Poly 모드와 다른 로더에 보입니다.

## 무엇을 소유하는가
- `dev.polymodloader.compat.forge`(`NeoForgeBridge`, `NeoForgeGameHost`, `NeoForgeModRequirements`, `NeoForgeInstallation`, `NeoForgePatchBundle`, `NeoForgeLoaderPatch`, `NeoForgeLaunch`, `MinecraftForgeBridge`, `ForgeGameHost`, `ForgeInstallation`, `ForgeBootModules`, `ForgePatchSet`, `ForgeBinaryPatch`, `ForgeTitleBranding`, `ForeignModIndex`, `ForgeModListPatch`, `PatchedClassReference`)
- `forge-host.jar`의 `ForeignModList`, `ForeignModFileInfo`, `ForeignModInfo`, `ForeignModFile`(다른 로더의 모드를 FML 모드 목록에 보이는 forgespi 보기)
- `ForgeTitleBranding`: Forge가 패치한 타이틀 화면은 바닐라 버전 글자 대신 `BrandingControl.forEachLine(boolean, boolean, ObjIntConsumer)`로 자기 브랜딩 줄을 아래에서부터 그립니다. 규칙 `poly:client_title_mod_counts_forge`(CLIENT, DISABLE_RULE, `RedirectCall`)가 그 호출을 `ForgeTitleBranding.forEachLine`으로 바꾸고, 훅은 Forge의 줄을 그린 뒤 같은 소비자에 다음 번호로 로더별 모드 수 줄을 넘겨 Forge의 줄 바로 위에 같은 모양으로 그립니다. 대상은 `forge-releases.properties`의 네 릴리스(26.1-62.0.9, 26.1.1-63.0.2, 26.1.2-64.1.5, 26.2-65.1.5)에서 `javap`와 `ForgeTitleBrandingTest`(`-PforgePatchedClient` 또는 `-PforgeClientInstaller`+`-PforgeVanillaClient`, `-PforgeUniversal`)로 확인했습니다.
- `dev.polymodloader.compat.forge.modlauncher`와 ModLauncher의 `Launcher`·`Environment` 대체본(`src/forgeHost`). ModLauncher(LGPL-3.0)의 코드는 복사하지 않았고 공개 API의 계약을 따라 새로 썼습니다.

## 무엇을 하지 않는가
- NeoForge 모드는 기본값에서 진단만 합니다(`-Dpoly.neoforge=on`일 때만 실행). NeoForge 모드와 Fabric 모드를 함께 실행하지 않습니다. Forge 언어 공급자 jar는 아직 진단만 합니다.
- Forge 모드와 Fabric 모드를 함께 넣으면 Forge 쪽을 로드하지 않습니다(`POLY-COMPAT-207`).
- Forge 파일과 FML 라이브러리를 배포하지 않습니다. 사용자 PC에서 Forge Maven으로부터 받습니다.

## 의존성
`poly-bridge-api`, tomlj, XZ for Java(LZMA), gson. `forgeHost`는 ModLauncher·securemodules·fmlloader·forgespi의 API에 대해서만, `neoForgeHost`는 NeoForge의 FML 11(`loader`, `mergetool` API)에 대해서만 컴파일합니다(배포하지 않음).

실행할 때 JVM 클래스 경로에 Forge의 `securemodules`, `unsafe`, `JarJarFileSystems`, `roimfs`가 있어야 합니다. Java가 파일 시스템을 시스템 클래스로더에서만 찾기 때문입니다(Forge의 shim도 같음). 개발 실행은 처음부터 클래스 경로에 넣고(`forgeClassPath`), 설치한 Poly 모드 로더는 Forge 모드가 있을 때만 받은 jar를 Poly 모드 로더의 Java agent로 더합니다(`ForgeFileSystems`, ADR-0024). 둘 다 안 되면 `POLY-COMPAT-206`으로 Forge 모드를 로드하지 않습니다.

## 빌드·테스트
```powershell
.\gradlew.bat :poly-bridge-forge:check
.\gradlew.bat :poly-bootstrap:forgeGameTest     # Forge + 테스트 모드 forge_hello + Poly 모드 (네트워크, 26.2)
.\gradlew.bat :poly-bootstrap:forgeServerBoot   # Forge만 넣고 전용 서버 (네트워크, 26.2)
```

## 대표 흐름
검색에서 Forge 모드를 찾으면 런타임이 `gameHost`를 묻습니다. 호스트가 Forge 파일을 준비하고, 런타임은 패치된 jar로 변환 계획을 세운 뒤 게임 클래스로더를 만듭니다. 호스트가 FML을 시작해 레이어를 정의하고, 런타임은 Poly 모드와 게임 계층을 준비한 다음 Forge의 실행 핸들러로 게임을 시작합니다.

## 알려진 제한
- 검증 범위는 [`docs/plans/FORGE_SUPPORT.md`](../docs/plans/FORGE_SUPPORT.md)의 단계 표(G3~G9)에 있습니다.
- 이 버전 이전의 설치 프로그램으로 만든 런처 프로필·서버에는 Java agent가 없어서, Forge 모드를 넣으면 `206`이 다시 설치하라고 알립니다.
- 설치한 런처 프로필의 Forge는 런처를 재현한 `launcherProfileForgeTest`로만 확인합니다. 실제 Minecraft Launcher로 실행한 기록은 없습니다(ADR-0017과 같음).
- 패치된 jar에서 Poly 모드 로더 내장 규칙 `poly:server_brand`와 `poly:client_title_mod_counts`는 맞지 않아 꺼집니다(Forge가 서버 브랜드와 타이틀 화면 브랜딩을 직접 그림). 경고가 아니라 INFO로 남습니다.
- Forge 모드에게 다른 로더의 모드는 `ModList.getModFileById`·`isLoaded`로만 보입니다. `getModContainerById`(FML의 생명주기 객체), `getModFiles`·`getMods`(FML이 모드 로딩·리소스 팩에 씀), `LoadingModList.getModFileById`(구체 클래스)에는 없습니다(ADR-0025).
- [ADR-0009](../docs/adr/0009-loader-bridges.md)도 보세요.
