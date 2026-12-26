[English](README.md) | [한국어](README.ko.md)

# native-showcase-mod

Plexus 모드 로더 Native API의 모든 영역을 한 모드에서 사용하는 예제입니다. 실제 26.2에서 동작을 검증하는 기준 모드이기도 합니다.

| 영역 | 내용 |
|---|---|
| 콘텐츠 | 빛나는 블록 `glow_block`(밝기 12, 곡괭이 필요, 사용 시 `spark` 지급), 아이템 `spark`, 음식 `star_fruit`, 창작 탭 배치 |
| 데이터 | 전리품 테이블, 레시피 2개, `#minecraft:mineable/pickaxe` 태그(`src/main/resources/data`) |
| 리소스 | 블록 상태, 모델, 아이템 모델, 텍스처, 영어·한국어 이름(`src/main/resources/assets`) |
| 명령어 | `/showcase info`, `/showcase add <a> <b>`(결과값 반환), `/showcase place <pos>`(권한 2) |
| 네트워크 | 채널 `native_showcase:greetings`. 접속 시 서버 → 클라이언트 환영, 클라이언트 → 서버 응답 |
| 이벤트 | `PlayerEvents.JOINED`, `BlockEvents.BROKEN`, `ClientEvents.TICK` |
| 상호작용 이벤트 | 보호 블록 `warded_block`(`InteractionContent`): 스파크 없이는 부술 수 없음(`BlockEvents.BREAK`, `EventPriority.HIGH`), 그 위에 놓기·사용·엔티티 사용·공격·블록 캐기 시작 거절(`PLACE`, `USE_BLOCK`, `USE_ENTITY`, `ATTACK_ENTITY`, `ATTACK_BLOCK`), 이름이 "Sealed"인 아이템 사용 거절(`USE_ITEM`), 놓인 위치(`PLACED`)와 거절된 부수기(`BREAK_CANCELLED`) 기록. 게임 테스트 7개 |
| 생명주기 이벤트 | `LifecycleContent`: 서버 `STARTING`/`STOPPED`, 오버월드 `LOADED`/`SAVING`/`UNLOADED` 로그, 리스폰 횟수를 엔티티 데이터에 세기(`PlayerEvents.COPY`, `RESPAWNED`), `EntityEvents.JOINED_WORLD`·`LEFT_WORLD`·`DIED` 기록, `PlayerEvents.TICK`을 플레이어마다 세기, `EntityEvents.ALLOW_DEATH`로 돼지를 살려 두기. 게임 테스트 4개(접속한 모의 플레이어의 사망·리스폰, 플레이어 틱, 들어옴·나감, 살아남는 돼지) |
| 태그 | `TagContent`: 코드로 `#native_showcase:warded`(보호 블록 판정에 사용), `#native_showcase:sparkly`, `#minecraft:mineable/pickaxe`에 항목 추가. `TagView`·`isBlockIn`·`isIn` 게임 테스트 2개 |
| 창작 탭 | 모드 탭 "Native Showcase"(`ContentRegistrar.creativeTab`): 빛나는 블록 아이콘, 모드 아이템과 자수정 조각. 창작 화면의 둘째 페이지 |
| 연료·퇴비·연소성 | `FuelContent`: 아이템 `ember`(`fuel(800)`, `compostable(0.5)`)는 화로에서 타고 퇴비통에 들어가며, 블록 `kindling_block`(`flammable(30, 300)`)은 불이 번집니다. 게임 테스트 3개 |
| 레시피 | `RecipeContent`: `WorldView.recipes()`로 작업대 격자, 화로, 용광로, 훈연기, 모닥불, 석재 절단기가 입력으로 무엇을 만드는지 묻습니다. 게임 테스트 2개 |
| 전리품 | `LootContent`: `LootEvents.MODIFY`가 보너스 상자 테이블에서 통나무를 빼고 `spark` 2개를 더합니다. 게임 테스트 1개 |
| 전투 | `CombatContent`: `EntityEvents.KILLED_OTHER`가 닭을 죽인 플레이어를 알려 주고, 원인 없는 죽음에는 불리지 않습니다. 게임 테스트 1개 |
| 채팅 | `ChatContent`: `ChatEvents.MESSAGE`가 `shout `로 시작하는 글을 대문자로 바꾸고 `spoiler`가 든 글을 버리며, 두 번째 리스너는 바뀐 글을 봅니다. 게임 테스트 1개 |
| 수면·겉날개 | `SleepContent`: `PlayerEvents.ALLOW_SLEEPING`이 침대를 막고, `EntityEvents.STARTED_SLEEPING`·`STOPPING_SLEEP`이 알리며, `PlayerEvents.ALLOW_FALL_FLYING`이 활공을 막습니다. 게임 테스트 2개 |
| 전송 | `TransferContent`: 상자와 세 면에서 본 화로의 `WorldView.itemStorage`, 가마솥의 `fluidStorage`. 게임 테스트 3개 |
| 거래 | `TradeContent`: `TradeRegistrar`로 초보 농부 거래, 지불 아이템이 둘인 견습 도구장이 거래, 떠돌이 상인의 흔한·드문 거래를 더하고, 설치되지 않은 직업과 아이템은 `PLEXUS-TRADE-001`로 건너뜁니다. 게임 테스트 2개 |
| 바이옴 변경 | `BiomeChanges`: `WorldgenRegistrar.addSpawn`이 오버월드 바이옴에 오셀롯을 더하고, 없는 몹은 건너뜁니다. 게임 테스트 1개 |
| 결과로 레시피 찾기 | `RecipeContent` 안: `RecipeLookup.producing`이 참나무 판자와 철 주괴를 만드는 레시피를 나열합니다. 게임 테스트 1개 |
| 설정·레지스트리 | `ApiToolsContent`: `ConfigSpec`이 `showcase-settings.properties`를 읽고(타입, 주석, 보정), `ModRegistry` `native_showcase:spells`가 마법 둘을 담아 ID로 찾아집니다. 게임 테스트 2개 |
| 클라이언트 | 키 바인딩 `K`(액션 바 표시), HUD 레이어 |
| 게임 테스트 | 9개(`ShowcaseGameTests`) |

```powershell
.\gradlew.bat :plexus-bootstrap:nativeApiGameTests      # 게임 테스트 9개 (헤드리스)
.\gradlew.bat :plexus-bootstrap:clientWorldReloadTest   # 클라이언트: 키 바인딩·HUD·네트워크 왕복 (창이 열림)
.\gradlew.bat :plexus-bootstrap:runClient               # 직접 플레이
```
