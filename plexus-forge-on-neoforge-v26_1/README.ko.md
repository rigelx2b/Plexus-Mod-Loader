# plexus-forge-on-neoforge-v26_1

[English](README.md) | 한국어

Minecraft 26.1, 26.1.1, 26.1.2에서 26.2와 모양이 다른 부분을 맡는 Forge on NeoForge 어댑터입니다(ADR-0051 결정 160).

## 하는 일

- `FluidOverlayBufferAdapter`: Forge 모드 유체의 화면 덮개를 `MultiBufferSource`에 그립니다.
- `EntityInteractAtAdapter`: NeoForge의 같은 이름 이벤트로 Forge의 `EntityInteractSpecific`을 보냅니다.
- `PictureInPictureBufferAdapter`: `BufferSource`로 만드는 Forge의 화면 속 화면 렌더러를 넘깁니다.
- `BlockEventBreakAdapter`: NeoForge가 이벤트 이름을 바꾸기 전인 26.1과 26.1.1에서 Forge의 블록 파괴 이벤트를 보냅니다.

## 소유

26.1~26.1.2에만 있는 게임·로더 클래스를 쓰는 `dev.plexusmodloader.compat.forge.adapter`의 어댑터.

## 하지 않는 일

- 모든 버전에 맞는 어댑터와 보조 클래스는 두지 않습니다. 그것과 전체 색인은 `plexus-forge-on-neoforge-v26_2`에 있습니다.
- 어떤 어댑터를 쓸지 정하지 않습니다. `ForgeAdapterCheck`(`plexus-bridge-forge`)가 링크되는 것만 설치합니다.

## 의존

`plexus-forge-on-neoforge-v26_2`. 컴파일에만: NeoForge 26.1이 패치한 게임과 API, Forge 26.1 universal jar, Forge 로더 라이브러리.

## 진입점

26.2 모듈의 `ForgeAdapters.install`이 색인을 읽어 부릅니다. `plexus-forge-on-neoforge-v26_3`이 세 모듈을 `forge-adapters.jar` 하나로 묶습니다.

## 빌드·테스트

```
.\gradlew.bat :plexus-forge-on-neoforge-v26_1:jar
.\gradlew.bat :plexus-bridge-forge:test --tests "dev.plexusmodloader.compat.forge.ForgeAdapterCheckTest"
```

## 흐름

색인은 같은 Forge 클래스에 어댑터를 두세 개 적습니다. 릴리스마다 하나만 링크되고, `ForgeAdapterCheckTest`가 고정된 로더 jar로 이를 확인합니다.

## 제한

26.1로만 컴파일합니다. 26.1 게임 창에서 덮개나 화면 속 화면 렌더러를 확인한 적은 없습니다.
