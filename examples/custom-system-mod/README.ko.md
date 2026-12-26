[English](README.md) | [한국어](README.ko.md)

# custom-system-mod

## 이 모듈이 하는 일
`plexus:game_brand` 시스템을 교체해 Minecraft가 보고하는 브랜드를 `plexus/example`로 바꾸고, 같은 지점에 교체 뒤의 브랜드를 보는 확장을 더합니다(ADR-0056).

## 무엇을 소유하는가
`com.example.plexus.brand.ExampleBrandProvider`, `com.example.plexus.brand.ExampleBrandExtension`, `plexus.mod.json`

## 무엇을 하지 않는가
Minecraft 클래스를 참조하지 않습니다.

## 의존성
`plexus-system-api`, SLF4J(compileOnly)

## 주요 진입점
`ExampleBrandProvider`(`replacesSystems`에 선언, 권한 `system.provider.replace`). `ExampleBrandExtension`(`extendsSystems`의 `brand` 지점에 선언, 권한 `system.provider.extend`)은 쪽마다 한 번 브랜드를 로그로 남기고 바꾸지 않고 돌려줍니다.

## 빌드·테스트
```powershell
.\gradlew.bat :plexus-bootstrap:clientWorldReloadTest
```

클라이언트 로그 `plexus:game_brand reported 'plexus/example' to Minecraft (CLIENT)`를 확인합니다.

## 대표 흐름
Plexus 모드 로더가 메타데이터의 교체·확장 선언을 읽어 충돌이 없음을 확인한 뒤 제공자와 확장을 만듭니다. Minecraft가 브랜드를 물으면 버전 어댑터 훅이 교체 구현의 `plexus/example`을 받고, 확장이 그 값을 보고 그대로 넘깁니다. 창 없이 `:plexus-bootstrap:worldCreateSaveTest`가 `[custom_system_mod] Brand extension saw 'plexus/example' (DEDICATED_SERVER)`를 확인합니다.

## 알려진 제한
개발 실행(`runClient` 등)에 항상 포함되므로, 개발 중 게임 브랜드는 `plexus/example`로 보입니다.
