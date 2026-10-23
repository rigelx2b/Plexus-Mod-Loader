# poly-version-adapter-api

## 이 모듈이 하는 일
Minecraft 버전마다 다른 지식(게임 진입점, 내장 변환 규칙)을 담는 어댑터 계약을 정의합니다.

## 무엇을 소유하는가
`dev.polymodloader.game.version.GameVersionAdapter`

## 무엇을 하지 않는가
특정 버전의 클래스·메서드 이름을 담지 않습니다.

## 의존성
`poly-runtime-api`, `poly-transform-api`(api)

## 주요 진입점
`GameVersionAdapter`(`ServiceLoader`로 탐색)

## 빌드·테스트
```powershell
.\gradlew.bat :poly-version-adapter-api:check
```

계약 사용은 `PolyRuntimeTest`의 `TestGameVersionAdapter`로 검증합니다.

## 대표 흐름
런타임은 게임 jar의 `version.json` id가 `gameVersion()`과 정확히 같은 어댑터를 고릅니다. 없으면 `POLY-BOOTSTRAP-002`.

## 알려진 제한
버전 범위 매칭은 없고, 정확한 버전만 매칭합니다.
