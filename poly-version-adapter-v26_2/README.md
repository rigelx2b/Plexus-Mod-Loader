# poly-version-adapter-v26_2

## 이 모듈이 하는 일
Minecraft 26.2 전용 지식을 담습니다. 클라이언트/서버 진입점과 브랜드 변환 규칙 2개가 있습니다.

## 무엇을 소유하는가
`dev.polymodloader.game.version.v26_2.Minecraft26_2Adapter`와 `META-INF/services` 등록

## 무엇을 하지 않는가
다른 버전을 지원하지 않습니다. 이 모듈 밖에 Minecraft 이름을 두지 않습니다.

## 의존성
`poly-version-adapter-api`. Minecraft jar에는 컴파일 의존하지 않습니다. 이름은 `javap`로 검증한 문자열입니다.

## 주요 진입점
`Minecraft26_2Adapter`

## 빌드·테스트
```powershell
.\gradlew.bat :poly-bootstrap:serverBootSmokeTest
```

실제 26.2에서 규칙 승인과 적용을 확인합니다. 클라이언트는 `:poly-bootstrap:runClient`로 확인합니다.

## 대표 흐름
`poly:client_brand`(CLIENT)와 `poly:server_brand`(양쪽)가 `"vanilla"`를 `"poly"`로 바꿉니다. 실패 정책은 DISABLE_RULE입니다.

## 알려진 제한
대상 jar SHA-1은 client `2dc72797…`, server bundler `823e2250…`입니다. 26.3 이상은 새 어댑터 모듈이 필요합니다.
