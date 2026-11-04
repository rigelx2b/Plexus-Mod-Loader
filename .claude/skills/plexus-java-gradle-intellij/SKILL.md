---
name: plexus-java-gradle-intellij
description: Plexus 모드 로더 저장소에서 Gradle 빌드 스크립트·build-logic convention plugin·Gradle Wrapper·JDK toolchain·버전 카탈로그·지원 Minecraft 버전 목록·멀티모듈 구성·IntelliJ IDEA import/실행 구성/디버깅을 만들거나 고치거나 검증할 때, 또는 gradlew 빌드·테스트 명령을 실행하거나 그 실패("JAVA_HOME is not set", PKIX, Spotless, -Werror 경고, 의존성 해석 오류)를 고칠 때 사용한다. 새 Minecraft 버전 추가, 의존성 버전 올리기, build-logic의 Gradle 작업 클래스(ModCorpusTask, 벤치마크·게임 실행 작업 등)를 고친 뒤 확인하기, 바꾼 범위에 맞는 검증 작업을 고르기("뭘 돌려서 확인해야 돼?")에도 쓴다.
---

# Plexus 모드 로더 Java · Gradle · IntelliJ 개발 루프

**공통 기준:** `plexus-architecture-and-code-style`. 검증 명령 목록은 `AGENTS.md`에 있고, 여기서는 고르는 법과 함정을 다룬다.

## 현재 구성

- Gradle Wrapper 9.8.1, Kotlin DSL. 의존성 버전은 `gradle/libs.versions.toml`, 지원 Minecraft 버전과 버전별 Java는 `gradle/minecraft-versions.properties` 한 곳에서만 관리한다(ADR-0002, ADR-0011).
- 공통 설정은 `build-logic/`의 convention plugin: `plexus.java-conventions`(toolchain 25, `-Xlint:all -Werror`, JUnit 6, Spotless + palantir-java-format), `plexus.minecraft-dev`·`plexus.minecraft-compile`·`plexus.minecraft-versions`(게임 jar 준비·실행·게임 테스트), `plexus.sdk-repository`, `plexus.mod-template`, 모드 개발자용 `dev.plexusmodloader.mod`.
- 개발 환경 설명: `docs/contributing/dev-environment.md`, `docs/contributing/build-and-test.md`, `docs/DEVELOPMENT_IN_INTELLIJ.md`.

## 실행 전 함정 (이 개발 PC)

- **`JAVA_HOME is not set`**: 에이전트 셸에는 `JAVA_HOME`도 PATH의 `java`도 없다. 명령마다 JDK 25를 지정한다: `$env:JAVA_HOME="C:\Program Files\Java\jdk-25.0.3"; .\gradlew.bat check`. `javap`·`jfr`·`jcmd`도 그 JDK의 `bin`에 있다.
- **`PKIX path building failed`**: 이 PC의 HTTPS는 Windows 인증서 저장소에만 있는 루트로 재서명된다. 네트워크를 쓰는 build-logic 작업은 `SystemTrustedTls`(JDK + `Windows-ROOT`)를 쓴다. 새 다운로드 코드도 같은 방식을 따른다.
- 시스템 `gradle` 대신 `.\gradlew.bat`을 쓴다. 오래 걸리는 작업(벤치마크, 호환성 묶음)은 백그라운드로 돌리고 끝날 때 결과를 읽는다.
- 창이 열리는 작업(`runClient`, `clientWorldReloadTest`, `frameBenchmark`, `launcherProfileTest`)은 헤드리스 검증을 마친 뒤 하나씩만 실행한다(GPU 드라이버 오류로 재부팅된 적 있음).

## 규칙

- **버전을 임의로 올리지 않는다.** JDK, Gradle, 플러그인, 라이브러리 버전 변경은 이유와 호환성 근거를 남긴다(필요하면 ADR). Minecraft 버전 추가는 `.\gradlew.bat newMinecraftVersion -Pfrom=26.2 -Pto=<버전>`으로 모듈을 복사한 뒤 컴파일·테스트가 실패하는 곳을 고친다(`docs/contributing/new-minecraft-version.md`). 핫픽스는 모듈 없이 `hotfixes.<버전>`에 적는다.
- 공통 설정은 각 `build.gradle.kts`에 반복하지 말고 `build-logic`에 둔다. Gradle 작업 로직은 build-logic의 Java 클래스로 쓰고 단위 테스트를 붙인다.
- `-Werror`이므로 경고를 억누르지 말고 원인을 고친다. `@SuppressWarnings`는 범위를 좁히고 이유를 적는다.
- 포맷 오류는 `.\gradlew.bat spotlessApply`로 고친다. 포매터 변경과 기능 변경은 커밋을 나눈다.
- 새 모듈은 `settings.gradle.kts`의 `include`에 추가하고 이름 `plexus-<책임>`을 디렉터리와 일치시킨다. 새 라이브러리는 라이선스를 확인하고, 배포물에 들어가면 `THIRD_PARTY_NOTICES.md`에 더한다.
- 저장소는 `FAIL_ON_PROJECT_REPOS`다. 저장소는 `settings.gradle.kts`에서만 추가하고, 그룹을 `exclusiveContent`로 묶는다.
- 공유 실행 구성은 `.run/`에 두되 같은 일을 하는 CLI 작업이 반드시 있어야 한다. 개인 IDE 설정은 빌드 조건이 되지 않는다.

## 어떤 검증을 돌릴까

| 바꾼 것 | 최소 검증 |
|---|---|
| 일반 Java 코드 | `check` |
| `build-logic/` | `-p build-logic check` + 그 작업을 실제로 실행 |
| 부트스트랩·클래스로더·게임 계층 | `check`, `worldCreateSaveTest`, `serverBootSmokeTest` |
| 브리지·호환성 판정 | `check`, `compatibilityMatrix` (필요하면 `compatibilityCorpus`) |
| 설치 프로그램 | `serverInstallTest`, 그다음 `launcherProfileTest`(창) |
| 모드 SDK·템플릿 | `publishSdk`, `newPlexusMod`로 만든 프로젝트 빌드 |

프로젝트가 정한 검증을 줄이지 않는다. 결과 보고에는 실행한 명령, 성공/실패, 테스트 수(성공/실패/스킵)를 적는다. Gradle 작업 이름이 확실하지 않으면 `.\gradlew.bat :plexus-bootstrap:tasks --all`로 확인한다.

## IntelliJ (설계서 §6.3)

- [ ] 루트를 열면 Gradle 프로젝트로 인식되고 모든 모듈·의존성이 보인다
- [ ] 테스트가 IntelliJ와 CLI에서 같은 결과
- [ ] `.run/`의 실행 구성으로 클라이언트·서버를 띄우고 런타임·샘플 모드에 브레이크포인트를 걸 수 있다

IntelliJ 안에서만 확인할 수 있는 항목은 "사용자 확인 필요"로 보고한다.
