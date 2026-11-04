[English](README.md) | [한국어](README.ko.md)

# plexus-game-v1_20_1

## 이 모듈이 하는 일
다시 매핑된 Minecraft 1.20.1 게임 클래스를 사용하여 Plexus Mod Loader Native API를 구현합니다. 변환 게임 클래스 로더에 의해 로드됩니다(ADR-0010, ADR-0019, ADR-0035).

## 무엇을 소유하는가
`dev.plexusmodloader.game.layer.v1_20_1.GameLayer1_20_1`, `GameHooks`, `InteractionHooks`, `LifecycleHooks`의 정적 훅 메서드, 그리고 `client.ClientHooks`, `client.CreativeTabPaging`, `client.TitleScreenModCounts`, `client.ItemTooltips`, `client.PlexusParticle`, `client.PlexusBlockEntityRenderer`, `client.PlexusScreen`, `client.PlexusContainerScreen`, `client.PlexusHumanoidRenderer`의 클라이언트 훅.
또한 1.20.1용 콘텐츠, 엔티티, 명령어, 월드 생성, 게임테스트, 네트워킹 계층 어댑터를 소유합니다.

## 무엇을 하지 않는가
공개 Plexus Mod Loader API(`dev.plexusmodloader.api.*`)에 Minecraft 내부 타입을 노출하지 않습니다. 다른 Minecraft 버전을 지원하지 않습니다.

## 의존성
`plexus-version-adapter-api`, `slf4j.api`, 그리고 다시 매핑된 Minecraft 1.20.1 클라이언트 jar(`compileOnly`, `plexus.minecraft-compile` 제공).

## 주요 진입점
`GameLayer1_20_1`

## 빌드·테스트
```powershell
.\gradlew.bat :plexus-game-v1_20_1:test
```
`BuiltInRulesTest`를 실행하여 `Minecraft1_20_1Adapter`에 정의된 총 72개 변환 규칙(서버/공통 47개, 클라이언트 25개)이 다시 매핑된 1.20.1 클래스에 정상 적용되고 public static 훅과 일치하는지 검증합니다.

## 제한 및 버전별 특성

- **정식 지원 버전(ADR-0035):** 1.20.1의 공통(서버) 및 클라이언트 Native API 계약을 완전히 구현합니다.
- **Configuration 네트워크 단계 부재:** Minecraft 1.20.1에는 Configuration 네트워크 단계(`ServerConfigurationPacketListenerImpl` / `CommonListenerCookie`)가 존재하지 않습니다. 모드가 선언한 구성 교환은 로그인 쿼리로 실행합니다(`ConfigurationExchanges`). 로그인은 각 교환의 응답이나 시간 초과를 기다립니다. 게임은 600틱이 지나면 로그인을 끝내므로 모드의 시간 제한 합계는 그보다 짧아야 합니다.
- **모던 셰이더 파이프라인 부재:** Minecraft 1.20.1에는 최신 RenderPearl 파이프라인이나 `GlRenderPass`/`SubmitNodeCollector`가 존재하지 않습니다. 커스텀 셰이더 uniform 바인딩 및 쿼드 렌더링은 안전하게 바이패스됩니다.
- **GameTest 진입점:** 1.20.1에는 바닐라 `net.minecraft.gametest.Main`이 없으므로, 헤드리스 게임테스트는 자체 진입점 `dev.plexusmodloader.game.layer.v1_20_1.gametest.GameTestMain`에서 시작합니다.
