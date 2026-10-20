# native-showcase-mod

PolyLoader Native API의 모든 영역을 한 모드에서 사용하는 예제입니다. 실제 26.2에서 동작을 검증하는 기준 모드이기도 합니다.

| 영역 | 내용 |
|---|---|
| 콘텐츠 | 빛나는 블록 `glow_block`(밝기 12, 곡괭이 필요, 사용 시 `spark` 지급), 아이템 `spark`, 음식 `star_fruit`, 창작 탭 배치 |
| 데이터 | 전리품 테이블, 레시피 2개, `#minecraft:mineable/pickaxe` 태그(`src/main/resources/data`) |
| 리소스 | 블록 상태, 모델, 아이템 모델, 텍스처, 영어·한국어 이름(`src/main/resources/assets`) |
| 명령어 | `/showcase info`, `/showcase add <a> <b>`(결과값 반환), `/showcase place <pos>`(권한 2) |
| 네트워크 | 채널 `native_showcase:greetings`. 접속 시 서버 → 클라이언트 환영, 클라이언트 → 서버 응답 |
| 이벤트 | `PlayerEvents.JOINED`, `BlockEvents.BROKEN`, `ClientEvents.TICK` |
| 클라이언트 | 키 바인딩 `K`(액션 바 표시), HUD 레이어 |
| 게임 테스트 | 9개(`ShowcaseGameTests`) |

```powershell
.\gradlew.bat :poly-bootstrap:nativeApiGameTests      # 게임 테스트 9개 (헤드리스)
.\gradlew.bat :poly-bootstrap:clientWorldReloadTest   # 클라이언트: 키 바인딩·HUD·네트워크 왕복 (창이 열림)
.\gradlew.bat :poly-bootstrap:runClient               # 직접 플레이
```
