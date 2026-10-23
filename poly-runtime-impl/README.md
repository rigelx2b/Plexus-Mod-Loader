# poly-runtime-impl

## 이 모듈이 하는 일
Poly 모드 로더 로딩 파이프라인을 실행합니다. 순서는 부트스트랩 → 검색·분류 → 메타데이터 검증 → 의존성 해석 → 변환 계획 → 게임 클래스로더 → 엔트리포인트 → 게임 `main`입니다.

## 무엇을 소유하는가
`dev.polymodloader.runtime`(`PolyRuntime`, `LaunchConfiguration`, `LaunchedGame`)와 하위 패키지 `.discovery`, `.dependency`, `.compat`(`CrossLoaderModResolver` 로더를 넘는 의존성 판정, `ModLinkVerifier` 시작 전 바이트코드 링크 검사, `CrossLoaderLoadOrder` 엔트리포인트 순서), `.classloading`(`GameClassLoader`), `.lifecycle`, `.diagnostics`

## 무엇을 하지 않는가
JVM 진입점과 시스템 속성 해석(그것은 `poly-bootstrap`), 버전별 지식(그것은 어댑터)은 다루지 않습니다.

## 의존성
`poly-lifecycle-api`, `poly-version-adapter-api`(api); `poly-mod-metadata`, `poly-transform-engine`, slf4j-api, gson

## 주요 진입점
`new PolyRuntime().launch(LaunchConfiguration, String[] gameArgs)`

## 빌드·테스트
```powershell
.\gradlew.bat :poly-runtime-impl:check
```

`ModDependencyResolverTest` 12개, `CrossLoaderModResolverTest` 8개, `ModLinkVerifierTest` 7개, `CrossLoaderLoadOrderTest` 3개, `ModFileScannerTest` 3개, `ShutdownCoordinatorTest` 4개, `PolyRuntimeTest` 9개 등. `PolyRuntimeTest`는 합성 게임 jar와 모드 jar로 전체 파이프라인을 검증합니다.

## 대표 흐름
`docs/ARCHITECTURE.md`의 "실행 흐름"을 참고하세요. 단계마다 `[Poly 모드 로더] Phase …` 로그를 남깁니다.

## 알려진 제한
시스템 등록·교체와 런타임 모니터링은 아직 없습니다. 종료 단계는 JVM 종료 훅으로만 연결됩니다. 다른 로더의 모드는 엔트리포인트만 쓰는 Fabric 모드만 로드합니다. 링크 검사는 상수 풀의 참조만 보며, 리플렉션으로 찾는 클래스와 실제 실행 경로는 분석하지 않습니다.
