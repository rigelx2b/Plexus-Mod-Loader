# plexus-forge-on-neoforge-v26_3

[English](README.md) | 한국어

Minecraft 26.3에서 26.2와 모양이 달라진 부분을 맡는 Forge on NeoForge 어댑터입니다(ADR-0051 결정 156).

## 하는 일

- Forge 모드 유체의 화면 덮개를 전달합니다(`FluidOverlayExtractionAdapter`). 26.3은 그리기 전에 상태를 먼저 뽑습니다.
- 이 모듈과 `plexus-forge-on-neoforge-v26_1`, `plexus-forge-on-neoforge-v26_2`의 클래스를 `forge-adapters.jar` 하나로 묶습니다.

## 소유

`dev.plexusmodloader.compat.forge.adapter`에서 26.3 게임 클래스를 쓰는 어댑터.

## 하지 않는 일

- 두 버전에 모두 맞는 어댑터를 다시 두지 않습니다. 그 어댑터와 전체 목록은 `plexus-forge-on-neoforge-v26_2`에 있습니다.
- 어떤 어댑터를 쓸지 정하지 않습니다. `ForgeAdapterCheck`(`plexus-bridge-forge`)가 링크되는 것만 설치합니다.

## 의존

`plexus-forge-on-neoforge-v26_2`. 컴파일 전용: NeoForge 26.3의 패치된 게임과 API, Forge 26.3 universal jar와 로더 라이브러리.

## 진입점

26.2 모듈의 `ForgeAdapters.install`이 목록을 보고 부릅니다.

## 빌드·테스트

```
.\gradlew.bat :plexus-forge-on-neoforge-v26_3:jar
.\gradlew.bat :plexus-bridge-forge:test --tests "*ForgeAdapterCheckTest*"
```

## 흐름

목록에는 같은 Forge 클래스를 맡는 어댑터가 둘 있습니다. 26.3에서는 이 모듈의 것만, 26.2에서는 다른 하나만 링크됩니다.

## 제한

유체 덮개를 26.3 게임 창에서 확인하지 않았습니다.
