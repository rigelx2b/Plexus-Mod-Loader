# PolyLoader 모드 템플릿

PolyLoader Native 모드를 새로 시작하기 위한 독립 Gradle 프로젝트입니다.

## 새 모드 만들기

PolyLoader 저장소 폴더에서 이 템플릿으로 새 프로젝트를 만듭니다. 모드 ID, 이름, Java 패키지, 엔트리포인트 클래스, 프로젝트 이름이 모두 바뀐 채로 만들어집니다.

```powershell
.\gradlew.bat newPolyMod -PmodId=ruby_mod "-PmodName=Ruby Mod" "-PmodPackage=io.github.you.ruby"
```

폴더를 직접 복사해도 됩니다. 그때는 아래 "바꿀 곳"을 손으로 고칩니다.

## 준비 (PolyLoader가 공개 저장소에 올라가기 전까지)

PolyLoader 저장소에서 한 번 실행합니다.

```powershell
.\gradlew.bat publishToMavenLocal
.\gradlew.bat -p build-logic publishToMavenLocal
```

## 사용

```powershell
.\gradlew.bat build                  # 컴파일 + poly.mod.json 검증 + 리소스 생성·검사
.\gradlew.bat worldCreateSaveTest    # 게임 테스트 서버에서 이 모드를 로드하고 월드 생성·저장 (헤드리스)
.\gradlew.bat gameTests "-PpolyTests=my_mod:*"   # 이 모드의 게임 내 테스트 실행 (헤드리스)
.\gradlew.bat runClient              # 클라이언트 실행 (run/client)
```

IntelliJ IDEA에서는 폴더를 Gradle 프로젝트로 열고, `.run/runClient` 실행 구성을 실행하거나 디버그합니다.

## 리소스 파일

`build.gradle.kts`의 `polyResources`에 적은 블록·아이템은 아이템 정의, 모델, 블록 상태, 전리품, 영어 이름, 도구 태그를 빌드 때 만듭니다(`build/generated/poly-resources/main`). 그래서 이 템플릿의 `ruby`와 `ruby_block`에는 JSON 파일이 없습니다. `src/main/resources`에 같은 경로의 파일을 직접 쓰면 그 파일이 쓰입니다.

`build`는 `checkPolyResources`로 대문자 파일 이름, 깨진 JSON, 없는 모델·텍스처, 빠뜨린 네임스페이스를 찾아 알려 줍니다. 결과는 `build/reports/poly/resource-problems.txt`에 있습니다.

## 바꿀 곳

| 파일 | 내용 |
|---|---|
| `src/main/resources/poly.mod.json` | 모드 ID, 이름, 버전, 엔트리포인트, 의존성 |
| `src/main/java/com/example/mymod/MyMod.java` | 엔트리포인트(`CommonModInitializer`). 아이템 1개, 블록 1개, 게임 테스트 2개 예시 |
| `build.gradle.kts` | `polyResources`(생성할 리소스), `worldCreateSaveTest`에서 확인할 로그 줄 |
| `src/main/resources/assets/my_mod/` | 텍스처와 직접 쓰는 모델·번역. 데이터(레시피·전리품·태그)는 `data/my_mod/`에 둡니다 |
| `settings.gradle.kts` | 프로젝트 이름 |
| `gradle.properties` | `polyMinecraft=<버전>`: 실행·테스트에 쓸 Minecraft 버전(없으면 PolyLoader 기본 버전) |

`poly.mod.json`의 `"minecraft"`는 모드가 도는 버전입니다. Native API만 쓰면 `26.*`나 `>=26.2 <27`처럼 적어 새 버전에서도 다시 빌드하지 않고 쓸 수 있습니다. 특정 버전의 게임 코드에 기대는 모드는 `26.2`처럼 정확히 적습니다.

사용할 수 있는 API는 PolyLoader 저장소의 `docs/API_CATALOG.md`에 있습니다. 모든 API는 아직 `PREVIEW`입니다.
