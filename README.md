<p align="center">
  <img src="site/static/img/logo.svg" alt="PolyLoader" width="96" height="96">
</p>

<h1 align="center">PolyLoader</h1>

<p align="center">
  Minecraft: Java Edition 26.2용 모드 로더와 Native API<br>
  <a href="https://polyloader.dothome.co.kr/docs/">문서</a> ·
  <a href="https://github.com/xyrz47-spec/PolyLoader/releases/latest">내려받기</a> ·
  <a href="https://polyloader.dothome.co.kr/docs/getting-started/first-mod/">첫 Poly 모드 만들기</a> ·
  <a href="CHANGELOG.md">변경 기록</a>
</p>

<p align="center">
  <img alt="Minecraft 26.2" src="https://img.shields.io/badge/Minecraft-26.2-62b47a">
  <img alt="Java 25" src="https://img.shields.io/badge/Java-25-e76f00">
  <img alt="status alpha" src="https://img.shields.io/badge/status-alpha-f5b700">
  <img alt="license non-commercial" src="https://img.shields.io/badge/license-PolyLoader%20Non--Commercial-555">
</p>

---

PolyLoader는 Minecraft의 실행 기반은 그대로 두고, 그 위의 게임 시스템을 확장하고 교체하는 모드 로더입니다. 자체 API인 **Native API**를 제공하고, 일부 Fabric 모드도 함께 실행합니다.

**Poly 모드**(영어: Poly Mod)는 Native API로 만들어 PolyLoader에서 실행하는 모드입니다. Fabric 모드, Forge 모드처럼 부르는 이름입니다.

> **알파 버전입니다.** 지원하는 Minecraft 버전은 26.2 하나이고, API는 바뀔 수 있습니다. 중요한 월드는 백업하세요.

## 설치 (플레이어)

1. Minecraft Launcher에서 바닐라 26.2를 한 번 실행했다가 끄고, 런처를 닫습니다.
2. [릴리스 페이지](https://github.com/xyrz47-spec/PolyLoader/releases/latest)에서 내려받습니다.
   - Windows: `PolyLoader-<버전>.exe`. Java를 따로 설치하지 않아도 됩니다. 런처가 받아 둔 Java를 씁니다.
   - macOS·Linux: `PolyLoader-<버전>.jar`. Java 17 이상에서 실행합니다(`java -jar PolyLoader-<버전>.jar`).
3. **설치**를 누릅니다.
4. 런처에서 **PolyLoader 26.2** 프로필을 고르고 플레이합니다. 모드는 런처 폴더의 `mods/`에 넣습니다.

자세한 내용과 제거 방법은 [설치 안내](https://polyloader.dothome.co.kr/docs/getting-started/install/)에 있습니다. 설치 프로그램은 코드 서명이 없어 Windows에서 SmartScreen 경고가 뜰 수 있습니다.

## 모드 만들기

Poly 모드는 Java 25와 Gradle로 만듭니다. 명령 한 줄로 프로젝트를 만들고, 게임을 켜지 않고도 게임 테스트로 확인할 수 있습니다.

- [첫 Poly 모드 만들기](https://polyloader.dothome.co.kr/docs/getting-started/first-mod/): 자라는 크리스털 모드 **Crystal Garden**을 처음부터 만듭니다. 완성본은 [`examples/crystal-garden`](examples/crystal-garden)에 있습니다.
- [Native API 안내](https://polyloader.dothome.co.kr/docs/native-api/)와 [API 레퍼런스](https://polyloader.dothome.co.kr/docs/api-reference/)

Native API로 할 수 있는 일:
- 블록·아이템·몹·효과 만들기
- 블록 엔티티와 메뉴
- 월드 생성과 차원
- 명령어와 권한
- 네트워크와 접속 확인
- 저장 데이터와 동기화
- HUD·화면·셰이더 그리기
- 게임 내 테스트
- 게임 시스템 교체
- 선언형 바이트코드 변환

공개 API에는 Minecraft 클래스가 드러나지 않습니다. 그래서 Native API만 쓰는 모드는 `"minecraft": ["26.*"]`처럼 버전 범위를 적어 둘 수 있습니다.

## 호환성

| 모드 | 상태 |
|---|---|
| Poly 모드 | 지원 |
| Fabric 모드 | 실험적. 엔트리포인트와 Fabric Loader API만 쓰는 모드는 실행됩니다. Mixin을 쓰는 모드는 아직 실행되지 않습니다 |
| NeoForge·Forge 모드 | 실행하지 않음. 필요한 기능을 진단해 로그에 남깁니다 |

PolyLoader는 실행할 수 없는 모드를 게임이 시작하기 전에 이유와 함께 제외합니다. 실제 인기 모드 124개로 이 판정을 검증했고, 판정 중 예외나 크래시는 없었습니다. 자세한 기준과 결과는 [호환성 문서](https://polyloader.dothome.co.kr/docs/reference/compatibility/)에 있습니다.

## 성능

성능은 측정한 결과로만 말합니다([`docs/PERFORMANCE.md`](docs/PERFORMANCE.md)).

- 시작 시간, 서버 틱 시간, 메모리: 바닐라와의 차이가 측정 편차 안에 있습니다.
- 클라이언트 프레임 시간: 개발용 모드를 함께 넣은 측정에서 PolyLoader 쪽이 약간 깁니다.

## 소스에서 빌드

JDK 25와 Git이 필요합니다. 첫 빌드는 Mojang 서버에서 Minecraft를 내려받아 해시로 검증합니다. Minecraft 파일은 저장소에 없고 재배포하지 않습니다.

```powershell
git clone <이 저장소 주소> polyloader
cd polyloader
.\gradlew.bat check                                   # 컴파일, 형식 검사, 테스트
.\gradlew.bat :poly-installer:installerDistributions  # 설치 파일 (poly-installer/build/distributions/)
.\gradlew.bat :poly-bootstrap:runClient               # 개발용 클라이언트 실행
```

macOS·Linux에서는 `./gradlew`를 씁니다. 모듈 구조, 검증 작업, 개발 현황은 [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md)에 있습니다. 작업 규칙은 [`AGENTS.md`](AGENTS.md)를 따릅니다.

## 라이선스

PolyLoader는 **PolyLoader Non-Commercial License 1.0**([`LICENSE`](LICENSE))을 따릅니다. 지금은 배포 파일과 문서만 공개하고 소스는 비공개이며, 오픈소스 공개는 나중에 검토합니다. 상업적 이용을 막으므로 OSI 기준의 오픈소스 라이선스는 아닙니다. 아래는 이해를 돕는 요약이며, 효력이 있는 것은 영어 원문입니다.

- **할 수 있는 것:** 비상업적 목적으로 사용, 소스 열람, 수정, 재배포
  - PolyLoader로 게임을 하고 서버를 운영할 수 있습니다. Minecraft 약관이 허용하는 후원·게임 내 판매도 괜찮습니다.
  - 영상·방송을 만들 수 있고, 수익 창출 영상도 괜찮습니다.
  - 모드를 만들어 배포할 수 있습니다.
- **하지 말 것:** PolyLoader나 수정본을 팔기, 유료 상품·모드팩·호스팅 상품에 넣기, 유료 서비스로 제공하기. 상업적 이용은 별도 라이선스가 필요합니다.
- **수정본을 배포할 때:**
  - 같은 라이선스로 배포합니다.
  - 고지를 유지하고, 수정본임을 밝힙니다.
  - 이름을 "PolyLoader"로 하지 않습니다.
- **자동 분석과 AI:**
  - PolyLoader를 입력으로 삼아 분석·디컴파일·번역·재생성해 만든 결과물은 이 라이선스의 파생물입니다. 사람이 했든, AI 같은 자동 도구("Reverse Engineering Anything", "클린룸 재작성")로 했든 같습니다.
  - 상업용 AI 학습·검색 자료로 쓸 수 없습니다.
  - 법이 보장하는 상호운용성 분석 권리는 그대로입니다.
- **모드:**
  - 공개 API만 쓰는 모드는 이 라이선스의 대상이 아닙니다. 모드 제작자가 자기 모드의 라이선스를 정합니다.
  - `templates/`와 `examples/`의 코드는 자유롭게 가져다 쓸 수 있습니다.
- **기여:** 기여한 내용은 프로젝트가 앞으로 오픈소스 등 다른 라이선스로 배포할 수 있도록 허락됩니다.

포함된 제3자 구성요소의 라이선스는 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)에 있습니다.

---

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
Minecraft는 Mojang Synergies AB의 상표입니다.
