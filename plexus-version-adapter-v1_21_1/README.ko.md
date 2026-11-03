[English](README.md) | [한국어](README.ko.md)

# plexus-version-adapter-v1_21_1

## 이 모듈이 하는 일
Minecraft 1.21.1 전용 지식을 담습니다. 클라이언트/서버 진입점과 내장 변환 규칙(브랜드, 타이틀 화면 모드 수, 레지스트리, 상호작용, 라이프사이클 및 이벤트 훅)이 있습니다.

## 무엇을 소유하는가
`dev.plexusmodloader.game.version.v1_21_1.Minecraft1_21_1Adapter`와 `META-INF/services` 등록.

## 무엇을 하지 않는가
다른 버전을 지원하지 않습니다. 이 모듈 밖에 Minecraft 이름을 두지 않습니다.

## 의존성
`plexus-version-adapter-api`. Minecraft jar에는 컴파일 의존하지 않습니다. 이름은 재매핑된 Mojang 1.21.1 jar와 대조 검증한 문자열입니다.

## 주요 진입점
`Minecraft1_21_1Adapter`

## 빌드·테스트
```powershell
.\gradlew.bat :plexus-version-adapter-v1_21_1:test
```

## 대표 흐름
`plexus:client_brand`(CLIENT)와 `plexus:server_brand`(양쪽)가 `"vanilla"`를 `"plexus"`로 바꿉니다. 실패 정책은 DISABLE_RULE입니다.

`plexus:client_title_mod_counts`(CLIENT, DISABLE_RULE)는 타이틀 화면 `TitleScreen.render`가 버전 글자를 그리는 `GuiGraphics.drawString(Font, String, int, int, int)` 호출을 게임 계층의 `client.TitleScreenModCounts.onVersionText`로 리다이렉트합니다(`RedirectCall`, ADR-0013).

## 1.21.11 / 26.1과 다른 점

**실험 버전입니다**(ADR-0019). Minecraft 1.21.1은 Mojang 이름으로 재매핑한 jar와 Java 25 위에서 동작합니다.
주요 변경 사항:
- 리소스 식별자: 26.x의 `Identifier` 대신 `net.minecraft.resources.ResourceLocation` 사용.
- 네트워크 Configuration 단계가 있습니다(`ServerConfigurationPacketListenerImpl`, `CommonListenerCookie`, `ServerCommonPacketListenerImpl.handleCustomPayload(ServerboundCustomPayloadPacket)`). `PlayerList.placeNewPlayer`도 1.21.11처럼 `(Connection, ServerPlayer, CommonListenerCookie)V`입니다.
- `PlayerList.canPlayerLogin`: `(SocketAddress, GameProfile)Component`.
- `PlayerList.respawn`: `(ServerPlayer, boolean, Entity$RemovalReason)ServerPlayer`.
- `LivingEntity.hurt(DamageSource, float)Z`가 있고 `hurtServer`는 없습니다(1.21.11은 `hurtServer(ServerLevel, DamageSource, float)`).
- `Block.playerWillDestroy`: 반환형이 `BlockState`.
- 크리에이티브 화면 마우스 입력: `mouseClicked(double, double, int)`, `mouseReleased(double, double, int)`, `mouseDragged(double, double, int, double, double)`, `mouseScrolled(double, double, double, double)`.

위 내용은 재매핑한 1.21.1 jar에 `javap`를 실행해 확인했습니다(2026-11-04).

## 제한

- 1.21.11의 클라이언트 키·마우스 버튼·마우스 휠 규칙(`plexus:client_key_input`, `plexus:client_mouse_button`, `plexus:client_mouse_scroll`)은 추가하지 않았습니다. 이 규칙의 훅은 `InputCodes`와 `MinecraftView`가 필요한데 이 모듈의 게임 계층에는 없으며, 1.21.1의 입력 메서드 시그니처(`KeyboardHandler.keyPress(long, int, int, int, int)`)도 다릅니다.
