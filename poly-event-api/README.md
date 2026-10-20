# poly-event-api

## 이 모듈이 하는 일
모드가 게임 이벤트를 받는 공개 API를 정의합니다. 타입이 있는 이벤트 키, 리스너 등록, 서버 생명주기 이벤트로 이루어집니다.

## 무엇을 소유하는가
`dev.polyloader.api.event`(`EventKey`, `EventRegistry`), `...event.server`(`ServerEvents`, `ServerView`, 리스너 3종)

## 무엇을 하지 않는가
이벤트를 직접 발생시키지 않습니다. 발생은 버전 어댑터 훅과 `poly-runtime-impl`의 `EventBus`가 맡습니다. Minecraft 타입을 노출하지 않습니다.

## 의존성
`poly-runtime-api`(api)

## 주요 진입점
`ModContext.events().register(ServerEvents.STARTED, server -> ...)`

## 빌드·테스트
```powershell
.\gradlew.bat :poly-runtime-impl:test --tests *EventBusTest
.\gradlew.bat :poly-bootstrap:worldCreateSaveTest
```

## 대표 흐름
`MinecraftServer.tickServer` 진입 훅이 서버마다 첫 틱에 `STARTED`를, 그 뒤 매 틱 `TICK`을 발생시킵니다. `stopServer` 진입 훅은 `STOPPING`을 발생시킵니다. 리스너가 예외를 던지면 그 리스너만 비활성화하고 `POLY-EVENT-001`로 보고합니다.

## 알려진 제한
이벤트는 서버 생명주기 3종뿐입니다. `ServerView.dedicated()`는 Minecraft가 보고하는 값이라, 게임 테스트 서버는 `false`입니다.
