<p align="center">
  <img src="site/static/img/logo.svg" alt="Poly Mod Loader" width="96" height="96">
</p>

<h1 align="center">Poly Mod Loader</h1>

<p align="center">
  A mod loader and Native API for Minecraft: Java Edition 26.1 – 26.2<br>
  <a href="https://www.polymc.net/docs/">Docs</a> ·
  <a href="https://www.polymc.net/download/">Download</a> ·
  <a href="https://www.polymc.net/docs/getting-started/first-mod/">Make your first Poly Mod</a> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="#한국어">한국어</a>
</p>

<p align="center">
  <img alt="Minecraft 26.1 – 26.2" src="https://img.shields.io/badge/Minecraft-26.1%20%E2%80%93%2026.2-62b47a">
  <img alt="Java 25" src="https://img.shields.io/badge/Java-25-e76f00">
  <img alt="status alpha" src="https://img.shields.io/badge/status-alpha-f5b700">
  <img alt="license non-commercial" src="https://img.shields.io/badge/license-PolyLoader%20Non--Commercial-555">
</p>

---

Poly Mod Loader is a mod loader that keeps Minecraft's launch foundation as it is and extends or replaces the game systems on top of it. It provides its own **Native API** and also runs some Fabric mods.

A **Poly Mod** is a mod made with the Native API that runs on Poly Mod Loader, the same way people say Fabric mod or Forge mod.

> **This is an alpha.** It supports Minecraft 26.1, 26.1.1, 26.1.2 and 26.2, and the API may change. Back up worlds you care about.

## Install (players)

1. Run the vanilla version you want (26.1, 26.1.1, 26.1.2 or 26.2) once in the Minecraft Launcher, quit the game, and close the launcher.
2. Download from the [download page](https://www.polymc.net/download/) (the files are the [GitHub releases](https://github.com/xyrz47-spec/Poly-Mod-Loader/releases/latest)).
   - Windows: `PolyModLoader-<version>.exe`. No separate Java install is needed; it uses the Java the launcher downloaded.
   - macOS and Linux: `PolyModLoader-<version>.jar`. Run it with Java 17 or newer (`java -jar PolyModLoader-<version>.jar`).
3. Click **Install**.
4. Pick the **Poly Mod Loader <Minecraft version>** profile (for example **Poly Mod Loader 26.2**) in the launcher and play. Put mods in the launcher folder's `mods/`.

The [install guide](https://www.polymc.net/docs/getting-started/install/) covers details and uninstalling. The installer is not code-signed, so Windows SmartScreen may warn about it.

## Make mods

Poly Mods are built with Java 25 and Gradle. One command creates a project, and game tests check it without opening the game.

- [Make your first Poly Mod](https://www.polymc.net/docs/getting-started/first-mod/): build **Crystal Garden**, a mod with growing crystals, from scratch. The finished mod is in [`examples/crystal-garden`](examples/crystal-garden).
- [Native API guide](https://www.polymc.net/docs/native-api/) and [API reference](https://www.polymc.net/docs/api-reference/)

What the Native API covers:
- blocks, items, mobs and effects
- block entities and menus
- world generation and dimensions
- commands and permissions
- networking and join checks
- saved data and sync
- HUD, screen and shader drawing
- in-game tests
- game system replacement
- declarative bytecode transforms

The public API exposes no Minecraft classes, so a mod that uses only the Native API can declare a version range such as `"minecraft": ["26.*"]`. How the API is growing toward what Fabric, Quilt, NeoForge and Forge mods can do is tracked in [`docs/API_PARITY_ROADMAP.md`](docs/API_PARITY_ROADMAP.md).

## Compatibility

| Mods | Status |
|---|---|
| Poly Mods | Supported |
| Fabric mods | Supported. Fabric mods run as under Fabric Loader, Mixin included. On 26.1 and 26.2, popular Fabric mods (138 on 26.2: Sodium, Iris, Lithium and more) play a world together on the client, save it and quit, and 100 start a real dedicated server; the only mods left out are ones Fabric Loader refuses too |
| Quilt mods | Supported. `quilt.mod.json` is read with Quilt Loader's rules, and Quilt mods get Quilt Loader's API, their Mixins and access wideners, next to Fabric, Forge and Poly Mods. On 26.1, 26.1.2 and 26.2, every Quilt-only build on Modrinth (114 on 26.2) was run: on the client they play a saved world, save it and quit, they create and save a world on the server and start a real dedicated server, and the installed launcher profile and server run them. The only mods left out are ones Quilt Loader refuses or cannot run too. Quilt Standard Libraries (QSL) have no release for 26.x, so mods that need QSL are left out with the reason. A jar with both `fabric.mod.json` and `quilt.mod.json` runs as a Fabric mod |
| NeoForge mods | Supported. Poly Mod Loader runs NeoForge and its loader FML themselves (NeoForge 26.1.0.19-beta on 26.1, 26.1.1.15-beta on 26.1.1, 26.1.2.122 on 26.1.2, 26.2.0.93 on 26.2). On 26.1, 26.1.2 and 26.2, popular NeoForge mods play a saved world on the client, save it and quit (54 on 26.2, Sodium and Iris included), create and save a world on the server and start a real dedicated server, next to Poly Mods; the installed launcher profile and server run them too. The only mods left out are ones NeoForge cannot run either. NeoForge mods also run in the same game as Fabric and Quilt mods (checked on 26.1, 26.1.2 and 26.2, with the client playing a saved world); Fabric injections that do not fit NeoForge's patch are skipped and reported (`POLY-COMPAT-138`). Not supported: NeoForge mods in the same game as MinecraftForge mods; the NeoForge mods are then left out with the reason (`POLY-COMPAT-221`). The first start with NeoForge mods downloads NeoForge's files |
| Forge mods | Supported. Poly Mod Loader runs Forge and FML themselves (Forge 62.0.9 on 26.1, 64.1.5 on 26.1.2, 65.1.5 on 26.2). On 26.1 and 26.2, popular Forge mods play a saved world on the client, save it and quit (40 on 26.2), create and save a world on the server and start a real dedicated server, also next to Fabric mods; the installed launcher profile and server run them too. The only mods left out are ones Forge refuses too. The first start with Forge mods downloads Forge's files |

Poly Mod Loader excludes mods it cannot run before the game starts, with the reason. This was checked against 124 real popular mods without a single exception or crash during assessment. The [compatibility page](https://www.polymc.net/docs/reference/compatibility/) has the criteria and results.

## Performance

Performance is stated only from measurements ([`docs/PERFORMANCE.md`](docs/PERFORMANCE.md)).

- Startup time, server tick time and memory: the difference from vanilla is within measurement noise.
- Client frame time: with the development mods installed, Poly Mod Loader is slightly slower.

## Build from source

You need JDK 25 and Git. The first build downloads Minecraft from Mojang's servers and checks it by hash (or copies it from [`MinecraftFiles/`](MinecraftFiles/README.md)). Minecraft files are not in the repository and are never redistributed.

```powershell
git clone <this repository> polymodloader
cd polymodloader
.\gradlew.bat check                                   # compile, format check, tests
.\gradlew.bat :poly-installer:installerDistributions  # installers (poly-installer/build/distributions/)
.\gradlew.bat :poly-bootstrap:runClient               # development client
```

On macOS and Linux use `./gradlew`. Module layout, verification tasks and development status are in [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md). Work rules are in [`AGENTS.md`](AGENTS.md).

## License

Poly Mod Loader is licensed under the **PolyLoader Non-Commercial License 1.0** ([`LICENSE`](LICENSE)). For now only the release files and the documentation are public; the source is private, and an open source release is being considered for later. Because it restricts commercial use, it is not an OSI open source license. The summary below is only a guide; the English license text is what applies.

- **You may:** use, read, modify and redistribute it for non-commercial purposes.
  - Play with Poly Mod Loader and run servers with it. Donations and in-game sales that the Minecraft terms allow are fine.
  - Make videos and streams, including monetized ones.
  - Make and distribute mods.
- **You may not:** sell Poly Mod Loader or a modified version, put it in paid products, modpacks or hosting products, or offer it as a paid service. Commercial use needs a separate license.
- **When you distribute a modified version:**
  - use the same license;
  - keep the notices and say that it is modified;
  - do not call it "Poly Mod Loader".
- **Automated analysis and AI:**
  - Anything made by analyzing, decompiling, translating or regenerating Poly Mod Loader is a derivative work under this license, whether a person did it or an automated tool such as an AI ("Reverse Engineering Anything", "clean-room rewrite").
  - It may not be used as material for commercial AI training or retrieval.
  - Interoperability analysis rights that the law guarantees are unaffected.
- **Mods:**
  - Mods that use only the public API are not covered by this license; mod authors choose their own license.
  - Code in `templates/` and `examples/` may be used freely.
- **Contributions:** contributions are licensed so the project can later distribute them under other licenses, such as an open source one.

Third-party components and their licenses are listed in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

## 한국어

Poly 모드 로더는 Minecraft의 실행 기반은 그대로 두고, 그 위의 게임 시스템을 확장하고 교체하는 모드 로더입니다. 자체 API인 **Native API**를 제공하고, 일부 Fabric 모드도 함께 실행합니다.

**Poly 모드**(영어: Poly Mod)는 Native API로 만들어 Poly 모드 로더에서 실행하는 모드입니다. Fabric 모드, Forge 모드와 같은 방식으로 부르는 이름입니다.

> **알파 버전입니다.** Minecraft 26.1, 26.1.1, 26.1.2, 26.2를 지원하며, API는 바뀔 수 있습니다. 중요한 월드는 백업하세요.

### 설치 (플레이어)

1. Minecraft Launcher에서 쓰려는 바닐라 버전(26.1, 26.1.1, 26.1.2, 26.2)을 한 번 실행한 뒤 런처를 닫습니다.
2. [릴리스 페이지](https://github.com/xyrz47-spec/Poly-Mod-Loader/releases/latest)에서 설치 파일을 다운로드합니다.
   - Windows: `PolyModLoader-<버전>.exe`. Java를 따로 설치하지 않아도 됩니다. 런처에 들어 있는 Java를 사용합니다.
   - macOS·Linux: `PolyModLoader-<버전>.jar`. Java 17 이상에서 실행합니다(`java -jar PolyModLoader-<버전>.jar`).
3. **설치**를 누릅니다.
4. 런처에서 **Poly 모드 로더 <Minecraft 버전>** 프로필(예: **Poly 모드 로더 26.2**)을 고르고 플레이합니다. 모드는 런처 폴더의 `mods/`에 넣습니다.

자세한 내용과 제거 방법은 [설치 안내](https://www.polymc.net/ko/docs/getting-started/install/)를 참고하세요. 설치 프로그램에 아직 코드 서명이 없어 Windows에서 SmartScreen 경고가 표시될 수 있습니다.

### 모드 만들기

Poly 모드는 Java 25와 Gradle로 만듭니다. 명령 한 줄로 프로젝트를 만들고, 게임을 켜지 않고도 게임 테스트로 확인할 수 있습니다.

- [첫 Poly 모드 만들기](https://www.polymc.net/ko/docs/getting-started/first-mod/): 자라는 크리스털 모드 **Crystal Garden**을 처음부터 만듭니다. 완성본은 [`examples/crystal-garden`](examples/crystal-garden)에 있습니다.
- [Native API 안내](https://www.polymc.net/ko/docs/native-api/)와 [API 레퍼런스](https://www.polymc.net/ko/docs/api-reference/)

Native API로 할 수 있는 일:
- 블록·아이템·몹·효과 만들기
- 블록 엔티티와 메뉴
- 월드 생성과 차원
- 명령어와 권한
- 네트워크와 접속 확인
- 저장 데이터와 동기화
- HUD·화면·셰이더 그리기
- 게임 내 테스트
- 게임 시스템 교체
- 선언형 바이트코드 변환

공개 API에는 Minecraft 클래스가 드러나지 않습니다. 그래서 Native API만 쓰는 모드는 `"minecraft": ["26.*"]`처럼 버전 범위를 적어 둘 수 있습니다.

### 호환성

| 모드 | 상태 |
|---|---|
| Poly 모드 | 지원 |
| Fabric 모드 | 지원. Mixin을 포함해 Fabric Loader에서처럼 실행됩니다. 26.1과 26.2에서 인기 Fabric 모드(26.2는 Sodium, Iris, Lithium 등 138개)를 함께 넣고 클라이언트에서 월드를 플레이하고 저장한 뒤 나오며, 100개가 실제 전용 서버 시작을 통과합니다. 빠지는 모드는 Fabric Loader도 실행하지 않는 경우뿐입니다 |
| Quilt 모드 | 지원. `quilt.mod.json`을 Quilt Loader 규칙으로 읽고, Quilt 모드에 Quilt Loader API와 Mixin·access widener를 주며 Fabric·Forge·Poly 모드와 함께 실행합니다. 26.1, 26.1.2, 26.2에서 Modrinth의 Quilt 전용 판 전부(26.2는 114개)를 넣고 클라이언트에서 저장된 월드를 플레이하고 저장한 뒤 나오며, 서버에서 월드를 만들고 저장하고 실제 전용 서버를 시작하고, 설치한 런처 프로필과 서버에서도 실행됩니다. 빠지는 모드는 Quilt Loader도 거부하거나 실행하지 못하는 경우뿐입니다. Quilt 표준 라이브러리(QSL)는 26.x 판이 없어 QSL이 필요한 모드는 이유와 함께 빠집니다. `fabric.mod.json`과 `quilt.mod.json`을 다 든 jar는 Fabric 모드로 실행합니다 |
| NeoForge 모드 | 지원. Poly 모드 로더가 NeoForge와 그 로더 FML을 그대로 실행합니다(26.1은 NeoForge 26.1.0.19-beta, 26.1.1은 26.1.1.15-beta, 26.1.2는 26.1.2.122, 26.2는 26.2.0.93). 26.1, 26.1.2, 26.2에서 인기 NeoForge 모드를 넣고 클라이언트에서 저장된 월드를 플레이하고 저장한 뒤 나오며(26.2는 Sodium·Iris를 포함해 54개), 서버에서 월드를 만들고 저장하고 실제 전용 서버를 시작합니다. Poly 모드와 함께도 되고, 설치한 런처 프로필과 서버에서도 실행됩니다. 빠지는 모드는 NeoForge도 실행하지 못하는 경우뿐입니다. Fabric·Quilt 모드와 한 게임에서도 실행됩니다(26.1, 26.1.2, 26.2에서 클라이언트로 저장된 월드를 플레이까지 확인). NeoForge 패치와 맞지 않는 Fabric 주입은 실행하지 않고 알립니다(`POLY-COMPAT-138`). 지원하지 않는 것: MinecraftForge 모드와 한 게임에서 실행. 그때는 NeoForge 모드가 이유와 함께 빠집니다(`POLY-COMPAT-221`). NeoForge 모드를 넣고 처음 시작하면 NeoForge 파일을 받습니다 |
| Forge 모드 | 지원. Poly 모드 로더가 Forge와 FML을 그대로 실행합니다(26.1은 Forge 62.0.9, 26.1.2는 64.1.5, 26.2는 65.1.5). 26.1과 26.2에서 인기 Forge 모드를 넣고 클라이언트에서 저장된 월드를 플레이하고 저장한 뒤 나오며(26.2는 40개), 서버에서 월드를 만들고 저장하고 실제 전용 서버를 시작합니다. Fabric 모드와 함께도 되고, 설치한 런처 프로필과 서버에서도 실행됩니다. 빠지는 모드는 Forge도 실행하지 않는 경우뿐입니다. Forge 모드를 넣고 처음 시작하면 Forge 파일을 받습니다 |

Poly 모드 로더는 실행할 수 없는 모드를 게임이 시작되기 전에 이유와 함께 제외합니다. 실제 인기 모드 124개로 이 판정을 검증했고, 판정 중 예외나 크래시는 없었습니다. 자세한 기준과 결과는 [호환성 문서](https://www.polymc.net/ko/docs/reference/compatibility/)에 있습니다.

### 성능

성능은 측정 결과만 근거로 말합니다([`docs/PERFORMANCE.md`](docs/PERFORMANCE.md)).

- 시작 시간, 서버 틱 시간, 메모리: 바닐라와의 차이가 측정 편차 안에 있습니다.
- 클라이언트 프레임 시간: 개발용 모드를 함께 넣은 측정에서 Poly 모드 로더 쪽이 약간 깁니다.

### 소스에서 빌드

JDK 25와 Git이 필요합니다. 첫 빌드는 Mojang 서버에서 Minecraft를 다운로드해 해시로 검증합니다. Minecraft 파일은 저장소에 없고 재배포하지 않습니다.

```powershell
git clone <이 저장소 주소> polymodloader
cd polymodloader
.\gradlew.bat check                                   # 컴파일, 포맷 검사, 테스트
.\gradlew.bat :poly-installer:installerDistributions  # 설치 파일 (poly-installer/build/distributions/)
.\gradlew.bat :poly-bootstrap:runClient               # 개발용 클라이언트 실행
```

macOS·Linux에서는 `./gradlew`를 씁니다. 모듈 구조, 검증 작업, 개발 현황은 [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md)에 있습니다. 작업 규칙은 [`AGENTS.md`](AGENTS.md)를 따릅니다.

### 라이선스

Poly 모드 로더는 **PolyLoader Non-Commercial License 1.0**([`LICENSE`](LICENSE))을 따릅니다. 지금은 배포 파일과 문서만 공개하고 소스는 비공개이며, 오픈소스 공개는 나중에 검토합니다. 상업적 이용을 막으므로 OSI 기준의 오픈소스 라이선스는 아닙니다. 아래는 이해를 돕는 요약이며, 효력이 있는 것은 영어 원문입니다.

- **할 수 있는 것:** 비상업적 목적으로 사용, 소스 열람, 수정, 재배포
  - Poly 모드 로더로 게임을 하고 서버를 운영할 수 있습니다. Minecraft 약관이 허용하는 후원·게임 내 판매도 괜찮습니다.
  - 영상·방송을 만들 수 있고, 수익 창출 영상도 괜찮습니다.
  - 모드를 만들어 배포할 수 있습니다.
- **할 수 없는 것:** Poly 모드 로더나 수정본을 팔기, 유료 상품·모드팩·호스팅 상품에 넣기, 유료 서비스로 제공하기. 상업적 이용은 별도 라이선스가 필요합니다.
- **수정본을 배포할 때:**
  - 같은 라이선스로 배포합니다.
  - 고지를 유지하고, 수정본임을 밝힙니다.
  - 이름을 "Poly 모드 로더"로 하지 않습니다.
- **자동 분석과 AI:**
  - Poly 모드 로더를 입력으로 삼아 분석·디컴파일·번역·재생성해 만든 결과물은 이 라이선스의 파생물입니다. 사람이 했든, AI 같은 자동 도구("Reverse Engineering Anything", "클린룸 재작성")로 했든 같습니다.
  - 상업용 AI 학습·검색 자료로 쓸 수 없습니다.
  - 법이 보장하는 상호운용성 분석 권리는 그대로입니다.
- **모드:**
  - 공개 API만 쓰는 모드는 이 라이선스의 대상이 아닙니다. 모드 제작자가 자기 모드의 라이선스를 정합니다.
  - `templates/`와 `examples/`의 코드는 자유롭게 가져다 쓸 수 있습니다.
- **기여:** 기여한 내용은 프로젝트가 앞으로 오픈소스 등 다른 라이선스로 배포할 수 있도록 허락됩니다.

포함된 제3자 구성요소의 라이선스는 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)에 있습니다.

---

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
Minecraft is a trademark of Mojang Synergies AB. Minecraft는 Mojang Synergies AB의 상표입니다.
