# PolyLoader 모드 템플릿

PolyLoader Native 모드를 새로 시작하기 위한 독립 Gradle 프로젝트입니다. 이 폴더를 복사해서 시작하세요.

## 준비 (PolyLoader가 공개 저장소에 올라가기 전까지)

PolyLoader 저장소에서 한 번 실행합니다.

```powershell
.\gradlew.bat publishToMavenLocal
.\gradlew.bat -p build-logic publishToMavenLocal
```

## 사용

```powershell
.\gradlew.bat build                  # 컴파일 + poly.mod.json 검증(validatePolyModJson)
.\gradlew.bat worldCreateSaveTest    # 게임 테스트 서버에서 이 모드를 로드하고 월드 생성·저장 (헤드리스)
.\gradlew.bat gameTests "-PpolyTests=my_mod:*"   # 이 모드의 게임 내 테스트 실행 (헤드리스)
.\gradlew.bat runClient              # 클라이언트 실행 (run/client)
```

IntelliJ IDEA에서는 폴더를 Gradle 프로젝트로 열고, `.run/runClient` 실행 구성을 실행하거나 디버그합니다.

## 바꿀 곳

| 파일 | 내용 |
|---|---|
| `src/main/resources/poly.mod.json` | 모드 ID, 이름, 버전, 엔트리포인트, 의존성 |
| `src/main/java/com/example/mymod/MyMod.java` | 엔트리포인트(`CommonModInitializer`). 아이템 1개와 게임 테스트 1개 예시 |
| `src/main/resources/assets/my_mod/` | 아이템 모델·이름. 데이터(레시피·전리품·태그)는 `data/my_mod/`에 둡니다 |
| `settings.gradle.kts` | 프로젝트 이름 |
| `build.gradle.kts` | `worldCreateSaveTest`에서 확인할 로그 줄 |
| `gradle.properties` | `polyMinecraft=<버전>`: 실행·테스트에 쓸 Minecraft 버전(없으면 PolyLoader 기본 버전) |

`poly.mod.json`의 `"minecraft"`는 모드가 도는 버전입니다. Native API만 쓰면 `26.*`나 `>=26.2 <27`처럼 적어 새 버전에서도 다시 빌드하지 않고 쓸 수 있습니다. 특정 버전의 게임 코드에 기대는 모드는 `26.2`처럼 정확히 적습니다.

사용할 수 있는 API는 PolyLoader 저장소의 `docs/API_CATALOG.md`에 있습니다. 모든 API는 아직 `PREVIEW`입니다.
