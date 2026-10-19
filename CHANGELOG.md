# Changelog

## 0.1.0-alpha.1 — 2026-10-19 (개발자 미리보기)

Minecraft 26.2 / Java 25 대상 첫 미리보기입니다. 모든 공개 API는 `PREVIEW`입니다.

- 부트스트랩, 변환 클래스로더, 로딩 파이프라인(검색 → 메타데이터 → 의존성 → 시스템 충돌 → 변환 계획 → 시스템 등록 → 엔트리포인트 → 게임 → 종료)
- `void.mod.json` 스키마 1: 엔트리포인트, 의존성, 충돌, 권한(`capabilities`), 시스템 교체, 변환 선언
- 시스템 교체 `vml:game_brand`, 서버 생명주기 이벤트
- 변환 엔진: 사전 계획, descriptor·바이트코드 사전조건, 충돌 거부, 진입 후크, 해시 기반 캐시
- 로더 브리지: Fabric 엔트리포인트 실행(Experimental), Fabric·NeoForge·Forge 기능별 진단
- 개발 도구: `dev.voidmodloader.mod` Gradle 플러그인, 모드 템플릿, 실제 게임 검증 작업, 혼합 로더 행렬, 시작 시간 벤치마크

알려진 제한은 `docs/sprints/PHASE_0*.md`의 "남은 제한"과 `docs/COMPATIBILITY.md`에 있습니다.
