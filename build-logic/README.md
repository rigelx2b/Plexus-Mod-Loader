# build-logic

## 이 모듈이 하는 일
저장소 공통 Gradle 설정(`poly.java-conventions`)과 Minecraft 개발 환경 플러그인(`poly.minecraft-dev`)을 Java로 구현합니다.

## 무엇을 소유하는가
`dev.polyloader.devtools.gradle`, `...gradle.minecraft`(다운로드·검증·실행 작업)

## 무엇을 하지 않는가
PolyLoader 런타임 코드가 아니며, 게임을 실행할 때 클래스 경로에 들어가지 않습니다.

## 의존성
Spotless Gradle 플러그인, Gson

## 주요 진입점
플러그인 ID `poly.java-conventions`, `poly.minecraft-dev`

## 빌드·테스트
```powershell
.\gradlew.bat check
```

included build로 컴파일되며, 실제 동작은 `serverBootSmokeTest`와 `runClient`로 검증합니다.

## 대표 흐름
Mojang version manifest를 기준으로 클라이언트·라이브러리·에셋을 SHA-1로 검증하며 받고, 서버 번들러는 SHA-256으로 검증하며 추출합니다. 결과는 `build/poly/minecraft/<version>-<side>.json` launch spec에 기록합니다.

## 알려진 제한
Configuration cache는 검증하지 않았습니다. Mojang manifest 형식이 바뀌면 영향을 받습니다(ADR-0002).
