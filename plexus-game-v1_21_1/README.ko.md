[English](README.md) | [한국어](README.ko.md)

# plexus-game-v1_21_1

## 이 모듈이 하는 일
다시 매핑된 Minecraft 1.21.1 게임 클래스를 사용하여 Plexus Mod Loader Native API를 구현합니다. 변환 게임 클래스 로더에 의해 로드됩니다(ADR-0010).

## 무엇을 소유하는가
`dev.plexusmodloader.game.layer.v1_21_1.GameLayer1_21_1`, `GameHooks`, `InteractionHooks`, `LifecycleHooks`의 정적 훅 메서드, 그리고 `client.ClientHooks`, `client.CreativeTabPaging`, `client.TitleScreenModCounts`의 클라이언트 전용 훅.

## 무엇을 하지 않는가
공개 Plexus Mod Loader API(`dev.plexusmodloader.api.*`)에 Minecraft 내부 타입을 노출하지 않습니다. 다른 Minecraft 버전을 지원하지 않습니다.

## 의존성
`plexus-version-adapter-api`, `slf4j.api`, 그리고 다시 매핑된 Minecraft 1.21.1 클라이언트 jar(`compileOnly`, `plexus.minecraft-compile` 제공).

## 주요 진입점
`GameLayer1_21_1`

## 빌드·테스트
```powershell
.\gradlew.bat :plexus-game-v1_21_1:test
```
`BuiltInRulesTest`를 실행하여 `Minecraft1_21_1Adapter`에 정의된 모든 변환 규칙이 다시 매핑된 1.21.1 클래스에 정상 적용되고 public static 훅과 일치하는지 검증합니다.

## 제한

- **이 계층은 구현이 아니라 부팅 뼈대입니다(실험 버전, ADR-0019).** `Minecraft1_21_1Adapter`가 부르는 훅 진입점만 선언하므로 변환 규칙이 적용되고 `BuiltInRulesTest`가 통과하지만, 훅 본문은 비어 있거나 그대로 돌려줍니다(`return null`, 원래 값). 게임에서 동작하는 것은 `ServerEvents.STARTED`·`TICK`·`STOPPING`(어댑터의 `Minecraft1_21_1Hooks`가 발행)과 타이틀 화면 모드 수(`client.TitleScreenModCounts`)뿐입니다.
- `ModContext`로 한 선언(콘텐츠, 명령어, 네트워크, 게임 테스트, 클라이언트, 태그, 속성, 월드 생성 등)은 런타임이 검증하고 시작 로그에 개수를 세지만, 이 계층은 게임에 아무것도 만들지 않습니다. `ContentInstaller`, `Views`, `WorldServices`, `EntityInstaller`, `Networking`, `GameTests`, `InputCodes`가 없고, 뷰가 버전별 코드를 필요로 하므로 복사가 아니라 새 클래스를 만들어야 합니다.
- 여기서는 `WorldEvents`, `PlayerEvents`, `BlockEvents`, `EntityEvents`, `InteractionEvents`, `ClientEvents`, `ServerEvents.STARTING`·`TICK_END`·`STOPPED`가 발생하지 않습니다. `level_tick`, `level_tick_end`, `server_tick_end`, `entity_attributes` 규칙은 적용되지만 빈 훅을 부르고, 클라이언트 입력 규칙은 추가하지 않았습니다.
- 게임 테스트 서버를 띄울 수 없습니다. Minecraft 1.21.1에는 `net.minecraft.gametest.Main`이 없고 `net.minecraft.server.Main`은 `--tests`를 받지 않습니다. `-PplexusMinecraft=1.21.1`에서 `worldCreateSaveTest`와 `compatibilityMatrix`는 여기서 멈추고(2026-11-04 확인), `serverBootSmokeTest`는 통과합니다.
