# plexus-forge-on-neoforge-v26_2

[English](README.md) | 한국어

NeoForge가 게임을 실행할 때 MinecraftForge API의 일부가 동작하게 하는 어댑터입니다(Forge on NeoForge, ADR-0051 결정 81).

## 하는 일

- NeoForge 이벤트를 듣고 같은 시점의 Forge 이벤트를 보낸 뒤, Forge 리스너의 답을 NeoForge 이벤트에 되돌려 씁니다.
- 두 API가 다르게 부르는 타입을 바꿉니다(`BlockSnapshot`, `Result`와 `TriState`, `ToolAction`과 `ItemAbility`).
- 어댑터마다 실행되는 쪽과 동작하게 하는 Forge 클래스를 `META-INF/plexusmodloader/forge-adapters.properties`에 적습니다.

## 소유

`dev.plexusmodloader.compat.forge.adapter` 패키지와 위 목록 파일.

## 하지 않는 일

- 어떤 모드를 실행할지는 정하지 않습니다. 어댑터가 그 릴리스에 링크되는지는 `ForgeAdapterCheck`(`plexus-bridge-forge`)가, 모드가 쓰는 클래스는 `ForgeOnNeoForgeScope`(`plexus-runtime-impl`)가 검사합니다.
- 이름만으로 짝이 맞는 이벤트는 여기 두지 않습니다. `plexus-bridge-forge`의 `ForgeEventPairs`에 있습니다.

## 의존

컴파일 전용: NeoForge 26.2가 패치한 게임과 API, Forge 26.2 universal jar와 로더 라이브러리. 다른 Plexus 모드 로더 모듈에는 의존하지 않습니다.

## 진입점

`ForgeAdapters.install`. 첫 Forge 모드를 만들 때 NeoForge 호스트가 부릅니다.

## 빌드와 테스트

```
.\gradlew.bat :plexus-forge-on-neoforge-v26_2:jar
.\gradlew.bat :plexus-forge-on-neoforge-v26_2:test
.\gradlew.bat :plexus-bridge-forge:test --tests "*ForgeAdapterCheckTest*"
.\gradlew.bat :plexus-bootstrap:forgeOnNeoForgeHello "-PplexusMinecraft=26.2"
```

첫 빌드는 컴파일에 쓸 NeoForge 클라이언트를 NeoForge 설치 프로그램으로 설치합니다(네트워크 필요).

## 흐름

1. 빌드가 이 jar를 `plexus-bridge-forge` 안에 `META-INF/plexusmodloader/forge-adapters.jar`로 넣습니다.
2. 실행 전에 `ForgeAdapterCheck`가 어댑터의 상수 풀을 이번 실행의 게임, NeoForge, Forge와 비교합니다. 링크되지 않는 어댑터가 필요한 모드는 제외됩니다(`PLEXUS-COMPAT-229`).
3. 호스트가 이 jar를 NeoForge 로더 라이브러리와 함께 정의하고, 모듈이 게임 계층을 읽게 합니다.
4. 링크되는 어댑터를 설치합니다.

## 제한

- 26.2로만 컴파일합니다. 다른 26.x 버전에서는 어댑터가 쓰는 것이 모두 있을 때만 실행됩니다.
- `MobSpawnEvent.FinalizeSpawn.getSpawnTag()`는 항상 `null`이고, 시련 생성기는 스포너가 없는 것으로 전달됩니다.
- `FillBucketEvent`는 `BucketItem.use` 안이 아니라 바로 앞에서 보내며, 그 메서드를 그대로 쓰는 아이템에만 보냅니다.
