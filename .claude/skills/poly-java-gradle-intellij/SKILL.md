---
name: poly-java-gradle-intellij
description: Poly 모드 로더 저장소에서 Gradle 빌드 스크립트·Gradle Wrapper·JDK/toolchain·버전 카탈로그·멀티모듈 구성·IntelliJ IDEA import/실행 구성/디버깅을 만들거나 고치거나 검증할 때, 또는 빌드·테스트 명령을 실행해야 할 때 사용한다.
---

# Poly 모드 로더 Java · Gradle · IntelliJ 개발 루프

**REQUIRED BACKGROUND:** `poly-architecture-and-code-style`의 공통 규칙.

## 개요

IntelliJ에서 저장소 루트를 열고 Gradle 동기화만으로 컴파일·테스트·실행·디버깅이 되어야 한다. 동시에 IDE 없이 CLI에서도 같은 결과가 나와야 한다(설계서 §6).

## 먼저 조사할 것

```powershell
Get-ChildItem -Force                     # gradlew.bat, settings.gradle.kts, gradle/ 존재 여부
Get-Content gradle\wrapper\gradle-wrapper.properties   # Wrapper Gradle 버전
Get-Content gradle\libs.versions.toml    # 버전 카탈로그
java -version                            # 설치된 JDK (Gradle JVM과 toolchain은 별개)
.\gradlew.bat --version
.\gradlew.bat projects                   # 실제 모듈 목록
.\gradlew.bat tasks --all                # 실제 작업 이름 확인 (추측 금지)
```

없는 파일은 "없음"으로 보고한다. 저장소에 Gradle 프로젝트가 아직 없다면 설계서 §21 첫 스프린트의 1–3번(저장소·Wrapper·대상 버전 선정)이 선행 과제임을 알린다.

## 규칙

- **버전을 임의로 올리거나 확정하지 않는다.** JDK, Gradle, 플러그인, Minecraft 버전은 현재 값을 유지한다. Minecraft 대상 버전과 그에 맞는 Java 버전은 공식 자료로 검증한 뒤에만 결정하고, 근거를 ADR에 남긴다. 확인 못 한 숫자는 `TBD`.
- 시스템 Gradle(`gradle`) 대신 `.\gradlew.bat`(Linux/macOS: `./gradlew`)을 쓴다.
- 빌드 스크립트는 Kotlin DSL(`*.gradle.kts`). 의존성 버전은 `gradle/libs.versions.toml` 한 곳에서 관리한다. 이미 다른 방식이 있으면 그것을 따른다.
- 공통 설정은 반복하지 말고 convention plugin(예: `build-logic/`) 등 한 곳에 둔다 — 기존 방식이 있으면 우선.
- Minecraft 실행용 Java와 Gradle 실행용 JVM을 구분해 검증한다(toolchain vs Gradle JVM, 설계서 §6.4).
- 멀티모듈은 실제 책임 경계가 생길 때 추가한다. 모듈 이름 `poly-<책임>`과 디렉터리 경로를 일치시킨다.
- 공유 실행 구성은 `.run/`에 둘 수 있지만 CLI 실행 경로도 반드시 있어야 한다. 개인 IDE 설정(`.idea/workspace.xml` 등)은 빌드 필수 조건이 되지 않는다.
- 새 모듈·플러그인·라이브러리를 추가하면 선택 이유, 유지보수 위험, 라이선스, 호환성을 ADR 또는 모듈 README에 기록한다.

## 검증 (완료 조건)

프로젝트가 정의한 검증을 **모두** 실행한다. 최소 범위로 줄이지 않는다.

```powershell
.\gradlew.bat build        # 존재하는 경우
.\gradlew.bat check        # 테스트 + 정적 검사 + 포맷 검사가 연결돼 있어야 함 (설계서 §7.4)
```

통합 테스트나 게임 실행 작업(`runClient`/`runServer` 등)은 `tasks --all`에서 실제 이름을 확인한 후에만 실행·문서화한다. 결과 보고에는 실행한 명령, 성공/실패, 테스트 수(성공/실패/스킵)를 적는다.

## IntelliJ 지원 체크리스트 (설계서 §6.3)

- [ ] 루트를 열면 Gradle 프로젝트로 인식
- [ ] 모든 모듈·의존성이 올바르게 표시
- [ ] 테스트가 IntelliJ와 CLI에서 같은 결과
- [ ] 샘플 모드 실행 구성이 재현 가능, 런타임·샘플 모드에 브레이크포인트 가능
- [ ] 포매터·검사 설정이 저장소에 버전 관리됨

IntelliJ 안에서 직접 확인할 수 없는 항목은 "사용자 확인 필요"로 보고한다.
