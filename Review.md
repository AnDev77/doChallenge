## 2026-12-11 증분 뉴스와 등락 근거 요약 연결

[실자료 로컬 인수·Spring proxy 오류 수정·원문 대조](docs/reviews/actual-news-local-acceptance-review.md). 실제 수집/키/모델 연결 결과와 이전 합성 시험을 구분한다. 원본 기사/키는 private runtime에 유지한다.

종료 근거: Java315/MySQL13/OpenSearch5/뉴스10/인프라11/JAR/Docker·WSL prod 프로필 통과. 실제 SPCX Gemini REVIEW 생성과 수치 참조23개/인용14개 대조·동일 입력 재사용을 확인했다. CAMT는 피드0건과 외부 보도 존재의 커버리지 빈틈을 기록했다. 공개 승인·원발행 시각 자동 정규화·가격 인과 규명은 완료로 세지 않는다. 후속 사용자 지시의 검증 후 feature push만 허용하며 원격 CI/Actions 수동 실행·운영 배포는 별도 미실행이다.

[구조·설계·검증·미완료·Learner's High 대조](docs/reviews/incremental-daily-briefing-review.md), [실제 자료 로컬 실행](docs/daily/local-actual-news-runbook.md). 고정 증분 근거와 수치/등락 설명·승인/공개를 연결한다. 로컬 합성 검증과 실제 제공자 인수는 구분하며 GitHub/Actions/배포는 실행하지 않는다.

## 2026-12-01 Java 전용 공개와 ECR 운영 검증

[변경 구조·선택 이유·시험·운영 점검·미검증 범위·Learner's High 대조](docs/reviews/java-only-publication-runtime-review.md)를 현재 리뷰로 사용한다. 아래 Python 연결 기록은 과거 이력이다.

# Review: 공개 브리핑 조회를 Python 내부 서비스와 연결

## 2026-11-30 최초 인프라와 운영 배포 경로 정리

- 사용자 목표: 첫 배포 전 연구를 제외하고 GitHub Actions 빌드·ECR 게시·SSM 운영 교체로 연결한다. ZIP 수동 업로드와 별도 EC2 후보 실행을 첫 배포 선행 조건에서 제외했다.
- 구조·파일: [production_release.py](deploy/production_release.py)는 immutable ECR·게시/배포 OIDC 역할·고정 SSM 문서를 렌더링하고 해시 고정 명령을 대기한다. [게시 workflow](.github/workflows/image-publish.yml)는 기존 CI의 동일 이미지 검사를 재사용한다. [배포 workflow](.github/workflows/production-deploy.yml)는 main의 수동 입력 digest/커밋을 검증하고 API를 교체한 뒤 공개 HTTPS/CORS를 검사한다. [실행 절차](deploy/production-release.md)에 GitHub/AWS/서버의 일회 설정과 반복 배포·복귀를 적었다.
- 이유·기능: 게시와 운영 변경 권한을 분리하고 검증한 같은 이미지를 재빌드 없이 배포한다. SSM에는 승인 helper를 포함해 서버의 변경 가능한 helper를 실행하지 않으며 Compose 해시가 다르면 중단한다. 고정 저장소·EC2·문서에 한정한 역할을 사용한다. 로컬 직접 publish/deploy도 유지하고 기본 저장소를 운영 `shockgraph-java`로 맞췄다.
- 기존 경계: 단일 API 교체의 짧은 중단, DB 마이그레이션 비복귀, 외부 인수 실패 시 수동 복귀, timeout 후 서버 작업 확인은 실행 문서에 명시했다. AWS 리소스 생성·배포·회원 실메일·LLM·연구 실행은 이번 코드 작성만으로 완료되지 않는다.
- 검증: 신규 SSM 계약 6개가 Windows Python 3.12에서 성공했다. 전체 54개 탐색 중 Windows의 fcntl/bash/Unix 파일권한 미지원으로 5개 실패·오류가 있어 전체 성공으로 기록하지 않는다. Linux 원격 CI에서 배포 전체·Java/Redis/JAR·이미지 회귀를 확인해야 한다. 로컬에 Java/Docker/WSL 런타임이 없어 해당 검증은 원격 CI 대상이다.
- Learner's High 대조: 테스트·마이그레이션 p.12의 전환/복구 확인을 digest 승격과 고정 명령·실패 경계에 적용했다. [개발 기록](docs/references/learners-high-development-log.md)·[포트폴리오 근거](docs/portfolio/java-rag-briefing-evidence.md)를 별도로 갱신했다. OIDC/ECR 설계 자체를 원본의 구현으로 귀속하지 않는다.

## 시작 상태와 범위

2026-11-15 KST. Java main `553d113`의 회원·채팅 API를 바탕으로, 웹 [브리핑 #9](https://github.com/AnDev77/shockgraph-web/pull/9)와 [Python 공시 브리핑 #18](https://github.com/AnDev77/ShockGarph_AI/pull/18)을 연결하는 GET 경로를 분리해 구현했다. 기존 Java 배포·관심 저장 초안과 별개이며 외부 운영 서버 설정은 변경하지 않았다.

## 구조와 확인 경로

| 코드 | 책임 |
|---|---|
| [BriefingController.java](src/main/java/com/fitmeet/briefing/BriefingController.java) | 4종목과 7일 범위의 공개 조회. 쓰기 API가 없고 응답은 캐시 금지로 전달한다. |
| [BriefingGateway.java](src/main/java/com/fitmeet/briefing/BriefingGateway.java) | 고정 내부 주소에 서버 전용 토큰을 붙인다. 호출자 쿠키·JWT·Origin을 전달하지 않는다. 리다이렉트, 64KiB 초과, 잘못된 HTTP 상태나 종목은 실패로 변환한다. 접속·읽기 제한과 동시에 최대 8회 호출 한도를 둔다. |
| [SecurityConfig.java](src/main/java/com/fitmeet/common/security/SecurityConfig.java), [AuthRateLimitConfig.java](src/main/java/com/fitmeet/auth/presentation/AuthRateLimitConfig.java) | GET만 비로그인 조회, 기존 허용 Origin으로 CORS 범위를 한정한다. |
| [application.yml](src/main/resources/application.yml) | Java에서 `BRIEFING_UPSTREAM_ORIGIN`과 `BRIEFING_INTERNAL_TOKEN`을 함께 받는다. 두 값이 비어 있으면 미연결 상태를 응답한다. |
| [서버 시험](src/test/java/com/fitmeet/briefing/BriefingGatewayTest.java), [보안·CORS 시험](src/test/java/com/fitmeet/briefing/BriefingHttpIntegrationTest.java) | 로컬 가짜 업스트림에 대한 실제 HTTP, 내부 인증, 외부 Origin·쓰기 차단, 잘못된 응답의 실패 변환. |

흐름: **React → 공개 Java GET → 서버 토큰을 붙인 내부 FastAPI 조회 → 사용자용 JSON**. 기존 Nginx는 /api/를 Java에 연결한다. 별도 Docker 내부 서비스 구성과 승인된 이미지 배포는 다음 단계다. 토큰을 브라우저 빌드 환경에 넣지 않는다. 조회 요청에서는 SEC나 LLM을 호출하지 않는다.

## 검증 및 한계

- 중간: CORS와 인증 규칙을 GET에 한정하고, 업스트림이 미설정이어도 기존 Spring 애플리케이션이 시작되도록 했다. 응답의 원문·내부 메타데이터 및 임의 URL을 요청 경로에 포함하지 않는다.
- 완료: 게이트에 브리핑 시험 5건과 JAR에 컨트롤러·게이트웨이가 포함되는지 확인하는 단계를 추가했다. 로컬 정적 diff 검사는 통과했다. 로컬 Gradle 래퍼의 첫 다운로드가 네트워크에 막혀 Java 시험과 실행 JAR은 원격 결과를 기준으로 판단한다.
- 내용 생성, 운영 Origin/TLS, 운영 토큰 및 Python 서버가 연결된 배포는 별도 검증이다. Python은 현 시점 CAMT 자료 부족으로 응답하므로 가짜 신규 브리핑을 표시하지 않는다. PR은 초안이며 배포·자동 병합은 수행하지 않는다.

## 공통 API·외부 예측 모델 확장 설계

2026-11-16. 친구의 딥러닝 모델을 같은 웹에서 제공하자는 요청을 반영했다. 위의 구현 기록은 보존하고 이번 문서 설계를 별도 기록한다.

- 시작: 세 저장소의 원격 main을 갱신하고 웹 #9·Java #23·Python #18이 미병합 초안임을 확인했다. Java 작업 트리는 깨끗했고 Python build/dist와 웹 node_modules는 수정하지 않았다. Java 열린 PR의 배포·관심 목록·채팅 변경과 이번 설계의 범위를 대조했다.
- 중간: Java 공통 API, Python 내부 API와 RAG/예측 워커, 별도 학습 환경으로 책임을 정의했다. 입력·시각·모델 버전·자원 명세, 영속 접수·중복 방지·재시도·결과 권한, 모델 교체·되돌리기를 설계했다.
- 확인 경로: [현재 방향](docs/current-product-direction.md), [상세 구조·명세·단계](docs/architecture/08-core-api-and-model-extension.md). AGENTS.md에 후속 작업의 시작 경로를 추가했다.
- 작업량: 문서 2개 추가, AGENTS.md와 이 Review.md 갱신. 실행 코드·의존성·운영 설정 변경 없음.
- 오류·불확실성: 첫 GitHub 메타데이터 조회의 인수 이름 오류를 수정해 재조회했다. 기존 계획의 MySQL 제품 저장과 PostgreSQL 연구 저장을 혼동하지 않도록 분리했다. 친구의 목표 변수·입력·CPU/GPU·메모리·학습/평가 범위는 아직 미수령이므로 배포 가능이나 정확도를 확정하지 않았다.
- 검증: 문서 상대 링크 10개, 실제 Java 코드 경로 3개, 코드 블록 짝과 diff 형식 검사를 통과했다. 이번 문서 변경으로 새 예측 시험·부하 시험·운영 시험을 수행했다고 주장하지 않는다. 최종 커밋의 원격 게이트 상태는 PR에서 확인한다.
- 판단: 기존 브리핑 게이트웨이를 확장하는 설계여서 전면 재작성은 필요하지 않다. 확장성은 구조 제안이며 실제 자원 격리·중복 실행 방지·모델 정확성은 후속 구현과 시험으로 입증해야 한다. 첫 출시 일정과 연구 HOLD를 유지한다.

## 토스 요약본 대조와 부하·장애 검증 보완

2026-11-16. 사용자가 보낸 2026-10-27 요약본의 원본/사본을 읽고 현재 구조와 대조했다. 사용자 자료의 요약을 확인했으며 이번에 원본 PDF 전체를 다시 읽었다고 주장하지 않는다.

- 시작: 깨끗한 작업 트리와 원격 #23의 `9f5bde8`을 확인했다. 이전 커밋의 배포 스택·이메일·채팅 게이트는 모두 성공했다. 이 CI는 이번 부하 계획을 실증한 결과가 아니다.
- 중간: 기존 구조의 중복 방지·작업 분리와 달리 구체 부하 조건·계측·개선 채택 기준이 부족함을 확인했다. SimpleBroker는 앱 간 공유되지 않으며 브리핑 HTTP 200도 failed 상태일 수 있는 실제 코드와 연결했다.
- 완료 범위: [부하·장애 검증 계획](docs/architecture/09-load-and-failure-validation.md) 추가, 구조 문서와 AGENTS 연결, 이 리뷰 기록. 4개 문서만 변경했다. 단계별 부하·지표·캐시 버전 경합·작업 복구·교차 앱 채팅·모델 간섭·Blue/Green 및 변경 전후 비교 기준을 작성했다.
- 오류·한계: 이전 요약본의 기술 제한·종목·화면 기술을 현재 결정으로 갱신했고, 4GB 서버에 구성요소를 나누는 것만으로 격리·고가용성이 확보되지 않음을 명시했다. 부하 하네스·Micrometer·공유 방송은 미구현이다. 실제 부하 시험·운영 장애 주입·GPU 시험·LLM 유료 호출은 수행하지 않았다.
- 문서 검증: 상대 링크 12개·실제 코드 경로 5개·Markdown 블록과 diff 형식 검사를 통과했다. 새 커밋의 CI는 별도 확인하며 그 통과를 성능 향상으로 쓰지 않는다.
- 객관적 판단: 설계가 측정 가능한 작업 카드로 구체화됐지만 아직 확장성 실증은 없다. 다음 구현은 기준 계측·합성 공급자·조회 부하 하네스이며, 측정 후 개선 대상을 하나 선택한다. 금융 예측 성능은 HOLD다.

### 참고 문서 보관

사용자가 준 2026-10-27 [토스 자료 적용 요약본](docs/references/toss-learners-high-server-3-adoption-plan.md)을 본문 수정 없이 보관하고, [부하·장애 검증 계획](docs/architecture/09-load-and-failure-validation.md)에서 연결했다. 당시 제안은 참고용이며 최신 종목·스택·부하 시험 결정은 현재 계획이 우선한다. 문서 3개를 변경했으며 실행 코드·설정·원본 PDF는 포함하지 않았다.
## 대표 종목 공통 목록과 관심 저장

2026-11-16 KST. 회원 관심 저장 초안 #16의 원격 커밋 aa01c34를 기준으로 새 분기를 만들었다. 새 목록 변경을 기존 #16 및 브리핑 #23에 섞지 않았다.

- 시작: 웹 최신 계획과 구조 검토를 확인하고 CAMT·SPCX·AVGO를 우선했다. 기존 관심 저장은 QQQ·SPY만 받고 교차 출처 허용 설정도 없었다.
- 변경: Java 공개 GET /api/v1/instruments와 관심 저장이 같은 카탈로그를 사용한다. 기존 5종목의 가시성과 기능 지원을 별도로 반환한다. 새 종목을 자동으로 개인 목록에 저장하지 않는다. 브리핑은 별도 통합이 완료될 때까지 꺼져 있다.
- 확인 코드: src/main/java/com/fitmeet/instruments/InstrumentCatalog.java, InstrumentController.java, src/main/java/com/fitmeet/watchlist/WatchlistService.java, src/main/java/com/fitmeet/auth/presentation/AuthRateLimitConfig.java.
- 검증: 인증·두 회원 분리와 반복 저장, 허용/거부 Origin, 3종목 추가, Docker MySQL 재기동 뒤 AVGO 보존을 시험에 포함했다. Java 21은 설치됐으나 Gradle 배포 파일 다운로드가 네트워크에서 차단되어 로컬 Java 전체 시험·JAR은 실행하지 못했다. diff·Python 구문 확인을 통과했다. Java/Redis/JAR/Compose는 원격 게이트에서 확인한다.
- 한계: 기존 4자리 티커 저장 계약과 V2 스키마를 유지한다. 미국 전체 종목 확장은 별도 고정 ID·마이그레이션·검색 구현이 필요하다. 동시 중복 PUT은 기존 DB 유일 제약이 막으며 성공 응답까지 보장하는 경쟁 시험은 이번 범위에 없다. 운영 설정·가격 공급·친구 모델·실제 배포는 변경하지 않았다.

### main 통합 확인

- 시작: 앞선 PR #10~#23 병합 뒤 #24를 main으로 돌리자 워크플로, 이 리뷰 파일, 공개 조회 보안 설정에서 충돌이 났다.
- 중간: 브리핑·관심 목록 시험 및 JAR 클래스 검사를 모두 남겼고, 브리핑과 대표 종목 GET만 익명 조회하도록 합쳤다. 기존 브리핑 기록과 이번 기능 기록을 함께 보존했다.
- 완료 근거: 로컬 충돌 표식 제거, `git diff --cached --check`, `python3 -m py_compile deploy/smoke_test.py`를 확인했다. 변경 파일 9개이며 최신 main과 합친 새 커밋의 Java·Redis·Docker CI는 별도로 확인해야 한다.
- 한계: 로컬 Gradle 배포 파일 다운로드가 네트워크에서 차단돼 Java 전체 시험·JAR을 로컬에서 다시 만들지 못했다. 운영 MySQL, 실제 사용자 채팅, SMTP, EC2 Blue/Green 전환은 이번 병합 검증에 포함되지 않는다.


## RAG Kafka 경계와 기능 리뷰 규칙

2026-11-17 KST. Python 초안 PR #18의 RAG 작업 Kafka 전달 실험을 Java 제품 경계에 반영한다. 이 문서 변경은 Java 코드, 배포 설정 또는 실행 동작을 바꾸지 않는다.

- 바뀐 파일과 구조: docs/current-product-direction.md는 Kafka를 Python 내부의 CAMT 요약 초안 작업 전달 실험에만 배치한다. Java BriefingGateway와 공개 GET은 검토된 결과만 조회한다. AGENTS.md는 앞으로의 Review.md에 바뀐 파일·구조·선택 이유·추가 기능·시험·한계를 적도록 정한다.
- 이유: Java 회원·채팅 요청과 외부 LLM·공시 원문 경계를 보존하고, Kafka 도입이 실제 브리핑 운영 연결이나 예측 성능 입증으로 오해되지 않게 한다.
- 시작·중간·완료: Python PR #18이 초안이고 Java main의 브리핑 GET이 읽기 전용임을 확인했다. 기존 예측 작업 설계의 브로커 미도입 단계와 이번 RAG 실험을 구분했다. 문서 변경만 제안하며 Java 실행 코드 시험·실 Kafka/LLM 연결·EC2 배포는 수행하지 않았다. 원격 PR 게이트는 새 커밋에서 확인한다.


## Java RAG 소유권 변경 (2026-11-17)

- 변경 파일·구조: AGENTS.md, 현재 제품 방향, 아키텍처 설계의 최상단 결정을 Java RAG·Kafka 담당으로 바꿨다. 하단 과거 Python 설계는 이력임을 명시했다.
- 이유: 사용자가 Java에서 RAG를 사용하기로 결정했다. Python #18은 main에 병합됐으나 Java RAG의 완료 증거가 아니다.
- 추가 기능·흐름: 문서상 Java CAMT 수집 → 검색·LLM 초안 → 검토·조회 → Java Kafka 작업 전달을 확정했다. 실행 코드 변경은 없다.
- 검증·한계: 세 저장소의 main·PR, Java Gateway와 웹 응답 계약을 확인했다. Java RAG/실 Kafka·LLM·배포는 아직 미검증이다.
## Blue/Green 전환 실패 후 공개 경로 복구 확인 (2026-11-17)

- 시작: Java main `a7758b3`의 전환 코드와 CI를 확인했다. 구·신 이미지가 같은 MySQL·Redis를 쓰고 정상 전환 후 수동으로 돌아오는 시험은 이미 있었다. 자동 복귀는 단위 시험으로 설정 파일만 확인했고 공개 API 재검사는 없었다.
- 변경 파일과 구조: [bluegreen.py](deploy/bluegreen.py)는 대기 검사 → 두 프록시 경로 기록·검사·재로드 → 공개 스모크 순서로 실행한다. 새 경로 기록 또는 후속 검사가 실패하면 이전 두 경로를 다시 쓰고 동일한 공개 스모크를 실행한다. [test_bluegreen.py](deploy/test_bluegreen.py)는 복귀 성공, 복귀 후 스모크 실패, 두 경로 중 하나만 기록된 실패를 다룬다.
- 이유와 기능: 설정 파일에 Blue라고 적혀 있어도 사용자가 가입하거나 채팅을 볼 수 있다는 뜻은 아니다. 이전 공개 스모크가 통과한 경우에만 복구를 확인했다고 보고한다. 복구 확인에 실패하면 추가 전환을 중단하고 점검하라는 오류를 내며, 복귀가 확인돼도 실패한 배포는 성공 코드로 반환하지 않는다.
- 중간 검증: [.github/workflows/bluegreen-runtime.yml](.github/workflows/bluegreen-runtime.yml)의 격리 환경에서 Green 공개 스모크 성공 직후 종료 코드 73으로 전환 실패를 주입한다. 복귀 후 같은 스모크가 직전 회원의 재로그인과 QQQ 기록 복구, 새 가입·STOMP, SPY 방 분리를 확인한다. Green에서 공개된 종목 목록이 복귀 후 고정 Blue 이미지에서 401을 반환하는지 추가로 검사해, 실제 라우팅도 확인한다.
- 확인한 오류와 조치: [첫 원격 실행](https://github.com/AnDev77/doChallenge/actions/runs/44033484826)은 자동 복귀에 성공했지만 같은 컨테이너에서 정상 전환 시험까지 연달아 돌리자 합성 가입이 가입 한도에 걸려 429를 반환했다. 정상·실패 시나리오를 각자의 새 Compose 환경으로 나눈다. 각 환경 안에서는 계속 Blue와 Green이 MySQL·Redis를 공유하며 앱 한도는 바꾸지 않았다.
- 작업량과 한계: 전환 코드·단위 시험·격리 CI·이 리뷰 등 4개 파일 변경. 로컬 배포 스크립트 전체 37건과 diff 검사 통과. 로컬 Java 시험·JAR은 Gradle 다운로드 네트워크 오류로 시작하지 못했고 Docker 데몬도 없어 격리 Compose는 PR 게이트에서 확인한다. 실제 EC2·SMTP·도메인/TLS·운영 복귀는 미검증이다. 운영 볼륨·트래픽·비밀 설정은 변경하지 않았다.


## Java RAG 라이브러리 호환 기반 (2026-11-17)

- 변경: build.gradle의 Spring Boot 3.3.5를 3.5.16으로 올리고 Spring AI BOM 1.1.8과 spring-ai-model 기본 모듈을 추가했다. Gradle 8.5·Java 21은 Spring Boot 3.5 요구 범위 안에 있어 유지했다.
- 이유: RAG를 Java에서 구현하기 위해 Spring AI 모델 인터페이스를 먼저 연결하고, 회원·채팅·Redis·MySQL·배포 이미지 회귀를 한 번에 확인한다. 외부 LLM 스타터와 API 키 설정은 실제 생성 기능 단계에서 고른다.
- 추가 기능: 브리핑 화면·API의 사용자 동작 변경 없음. 공시 수집·검색·Kafka 소비는 아직 미구현이다.
- 검증: Spring 공식 호환 조합(3.5.x/1.1.x)과 Gradle 요구 범위를 확인했다. PR #26의 Boot 3.5.16·Spring AI 1.1.8 변경 커밋에서 Java 전체 시험 2개, JAR·후보 이미지 검증 2개, Compose smoke, Blue/Green, 스키마 게이트가 모두 성공했다. SMTP 실발송과 후보 운영 기동·배포 작업은 조건부 단계여서 생략됐다. 실제 유료 LLM/실 Kafka·운영 배포는 하지 않았다.

## Java CAMT 공시 수집과 불변 원문 저장 (2026-11-17)

- 작업량·변경 파일: Java `briefing/ingestion` 패키지의 SEC 전송·목록 선택·HTML 청크·원문 파일·DB 저장·일회성 실행기, `V3__rag_source_documents.sql`, 수집 설정, jsoup 의존성, 세 가지 테스트와 [상세 코드 리뷰](docs/briefing/java-camt-ingestion.md)를 추가했다. 기존 공개 GET·회원·채팅 동작은 수정하지 않았다.
- 사용자 요청과 이유: Java가 RAG와 Kafka를 소유한다는 결정에 따라 먼저 근거가 될 공식 공시 버전을 Java/MySQL에 남긴다. LLM 응답의 인용을 감사하려면 URL만이 아니라 실제 원문 바이트의 해시·시각·파서 버전·청크 순서를 함께 보존해야 한다.
- 실행 순서: 명시적으로 활성화한 `CamtIngestionRunner` → `SecClient`의 고정 CIK 목록 → `SecFilingCatalog`의 CAMT·기준 시각·서식 검증 → SEC HTML 다운로드 → `FilingChunker`의 표 행/열 분리 → `RawFilingStore`의 해시 파일 → `FilingDocumentRepository`의 원문 버전 및 청크 DB 저장. 파일 경로와 각 코드의 경계·실행 방법은 상세 리뷰에 썼다.
- 정상·중복·정정·실패: 기본 기동에서 외부 호출 없음. 같은 accession·문서·원문 해시는 DB 유일 키로 중복 제거한다. 정정 공시나 바뀐 원문은 새 버전으로 기록한다. 다른 발행자·불완전한 SEC 배열·미래 문서·잘못된 파일명·리다이렉트·과대 응답·빈 본문은 실패 처리한다. 파일 쓰기 후 DB 실패 시 해시 파일만 남을 수 있으며 재실행으로 회복한다. 청크는 `PENDING`이라 색인·공개되지 않는다.
- 확인한 자료: SEC 실 CAMT 목록의 2026-11-04 6-K accession `0001178913-26-005000`과 HTML 원문 HTTP 200을 읽기 전용으로 확인했다. 11/17 현재 7일 밖의 공시이므로 새 공개 브리핑의 최신 근거로 간주하지 않는다.
- 테스트·한계: 카탈로그의 발행자/열 길이/정정·기간 선택, 표의 단위·숨겨진 텍스트, H2 MySQL 모드에서 V3 적용·원문 두 버전·중복 저장 시험을 추가했다. `git diff --check` 통과. 로컬 Gradle 8.5 다운로드는 네트워크 차단으로 실패해 Java 테스트와 실행 JAR 결과는 PR CI에서 확인한다. 유효한 SEC 연락처·운영 영속 볼륨·실 MySQL이 제공되지 않아 Java 수집기의 실제 쓰기 종단 시험은 미완료다. 검색·LLM·검토·Kafka·공개 조회 전환도 미구현이며 이번 단계의 성공으로 기록하지 않는다.
- PR 게이트 첫 실행: Java 시험 2개와 스키마 소스 게이트가 통과했다. Compose는 앱이 기동하고 JAR을 빌드했지만 기존 `deploy/smoke_test.py`가 최신 Flyway 버전을 2로 고정해 V3 도입을 실패로 판단했다. V2 적용 여부와 컨테이너 재생성 전후의 전체 성공 마이그레이션 집합을 검사하도록 고쳤다. 새 커밋에서 Compose·Blue/Green 재검증한다.
- 최신 PR 게이트: 수정 커밋 `d1e2b7b`에서 Java 전체 시험 2개, JAR 검증 2개, Compose 스모크, Blue/Green, 스키마 게이트가 모두 성공했다. SMTP 실발송·후보 운영 기동·배포는 조건부 건너뜀이다. SEC 제출 목록과 HTML은 읽기 전용으로만 확인했으며 Java 수집기로 실제 SEC→MySQL 쓰기를 검증한 것은 아니다.

### 종목별 SEC 발행자 설정으로 수정

- 사용자 지적: 첫 버전에는 CAMT 티커·CIK·6-K/20-F 서식이 `SecClient`, 목록 선택, 파일 URL, DB 저장에 반복 고정돼 있었다. 다음 종목마다 코드를 복사해야 하는 구조였다.
- 변경: `application.yml`의 `issuers` 목록에서 CAMT를 첫 설정값으로 두고 `SecIssuer`가 티커·10자리 CIK·허용 서식을 검증한다. `SecIngestionRunner`와 `FilingIngestionService`가 목록을 순회한다. `SecClient`는 설정 CIK로 SEC 주소를 만들고 `SecFilingCatalog`는 응답의 CIK와 티커를 모두 대조한다. `FilingDocumentRepository`는 해당 발행자 정보를 문서별로 저장한다. 임의 응답 URL을 따라가지 않는다.
- 추가된 기능과 경계: 검증된 다른 발행자 항목을 설정으로 추가해 같은 원문 저장·청크 경로를 재사용할 수 있다. 새 종목의 브리핑 공개, PDF·XBRL 처리, 종목별 인용 검증은 여전히 별도 작업이다. 코드 위치와 설정 예시는 [수집 흐름 설명](docs/briefing/java-camt-ingestion.md)에 정리했다.
- 검증: `application.yml`의 실제 CAMT 설정 바인딩, 서로 다른 CIK·서식·종목을 사용하는 두 발행자 선택, 잘못된 발행자 응답과 위험한 종목명 거절, 같은 accession·해시의 종목별 DB 격리를 시험에 추가했다. 최신 커밋의 원격 CI 결과는 별도로 확인한다.
- 최신 통합 게이트: `560a6e3`(main #27 병합 포함)에서 Java 전체 시험 2개, JAR·후보 이미지 검증 2개, Compose 스모크, 스키마 게이트, Blue/Green 정상 전환과 실패 주입 후 자동 복귀가 모두 성공했다. 후보 운영 기동·실 SMTP·배포는 실행 조건이 없어 건너뛰었다. 실제 SEC→Java→MySQL 원문 저장과 운영 영속 볼륨은 아직 미검증이다.
# Java 공시 키워드 검색 기준선 (2026-11-18)

## 시작 상태, 범위, 코드 위치

- 시작: Java main `97d4248`, SEC 수집 #28 head `2a42be2`에서 별도 브랜치를 만들었다. 이후 #28은 main `2f8704e`로 병합됐다. 기존의 다른 로컬 작업 트리와 미커밋 변경은 건드리지 않았다. 웹 11/16 주간 계획과 Java 11/17 제품 방향을 읽었지만, 그 계획의 11/18 공개 브리핑 목표가 달성됐다는 뜻은 아니다.
- 변경 파일: [SecIngestionRunner](src/main/java/com/fitmeet/briefing/ingestion/SecIngestionRunner.java), [KeywordReadinessService](src/main/java/com/fitmeet/briefing/retrieval/KeywordReadinessService.java), [EvidenceRetriever](src/main/java/com/fitmeet/briefing/retrieval/EvidenceRetriever.java), [검색·롤백 시험](src/test/java/com/fitmeet/briefing/retrieval/EvidenceRetrieverTest.java), [더 자세한 SQL·시각 설명](docs/briefing/java-keyword-retrieval.md), 이 Review.md. 새 마이그레이션·서버·공개 API는 없다.
- 추가 기능은 **내부 근거 후보 검색**이다. 브리핑 생성 코드가 아직 `EvidenceRetriever`를 호출하지 않으며 공개 GET은 `BriefingGateway` → Python 조회를 유지한다. 임베딩·LLM·검토·Kafka는 지금 실행되지 않는다.

## 호출 흐름: 원문 저장부터 검색 후보까지

1. `run-once=true`에서만 `SecIngestionRunner.run`이 `FilingIngestionService.collect`를 호출한다. SEC 제출 목록과 HTML을 검증하고 `FilingChunker`가 본문을 청크로 나눈다.
2. `RawFilingStore`가 원본 바이트를 SHA-256 파일에 보존한다. `FilingDocumentRepository.save`는 MySQL의 `rag_document`와 `rag_chunk`를 **한 DB 트랜잭션**에서 넣는다. 처음에는 `index_status='PENDING'`이다. 원본 파일 저장은 MySQL 트랜잭션 밖이므로 DB 실패 시 파일만 남을 수 있다.
3. 수집이 끝나면 실행기가 `KeywordReadinessService.markPendingReady(100)`을 반복한다. 청크 확인에 성공한 문서만 `KEYWORD_READY`가 된다. 이는 검색 가능 상태이지 벡터 임베딩 완료 상태가 아니다.
4. 다음 생성 단계에서 `EvidenceRetriever.search(symbol, query, asOf, lookbackDays, topK)`가 호출되면, 이번 단계의 SQL은 종목·시각·최신 원문 버전을 먼저 제한하고 최대 512개 키워드 일치 청크를 가져온다. Java가 일치 단어 수 등으로 정렬해 최대 8개 근거를 반환한다. 현재 이 마지막 호출자는 미구현이다.

## ① 시점 격리와 버전 숨김: 어떤 행이 왜 빠지는가

`accepted_at`은 SEC에 제출된 시각, `fetched_at`은 우리 DB에 수집된 시각이다. 예를 들어 17일 23:00 UTC에 접수됐지만 18일 01:00에 수집했다면 `asOf=17일 23:30` 검색에서는 **접수 시각 조건은 통과해도 수집 시각 조건에서 제외**된다. `accepted_at BETWEEN asOf-lookback AND asOf`와 `fetched_at <= asOf`를 둘 다 확인해야 우리 시스템의 과거 기록에 아직 없던 문서를 소급해서 쓰지 않는다. 이 조건은 시장 전체의 정보 이용 가능 시각까지 증명하지는 않는다.

동일 `symbol + accession + document_name`의 원문 바이트가 달라지면 `raw_sha256`이 다른 새 문서 행이다. SQL의 `NOT EXISTS`는 `asOf`까지 수집된 더 최신 행이 있으면 구버전을 제외한다. **최신 행의 `index_status`는 조건에 넣지 않는다.** 따라서 구버전은 `KEYWORD_READY`, 최신은 `PENDING`인 순간에도 구버전은 숨겨진다. 새 버전 준비 동안 근거가 비는 대신 교체된 원문을 현재 근거로 쓰지 않는 선택이다. 과거 `asOf`가 새 버전의 `fetched_at` 이전이면 당시 구버전은 계속 검색될 수 있다.

여기서 말하는 새 버전은 **같은 accession·파일명에서 원문 바이트가 바뀐 사례**다. SEC의 공식 `6-K/A` 수정 공시는 보통 **새 accession**이므로 이 SQL이 앞선 제출을 자동으로 숨기지 않는다. 공식 수정 관계 탐지와 대체 정책은 아직 없다. 반환한 `documentId`, `chunkId`, URL·해시·시각은 버전 추적에 쓰지만 **근거와 문장 사이의 의미 검증이나 LLM 환각 방지는 아직 구현하지 않았다.**

## ② 무결성 검사와 트랜잭션: 실패가 어디까지 되돌아가는가

`markPendingReady`는 `PENDING` 최대 100건의 ID를 읽고 문서마다 `rag_chunk`를 `ordinal_no` 순서로 가져온다. `1~1,000개`, `0부터 빈틈없는 순서`, `공백 아닌 본문`, `1,500자 이하`, `SHA-256(UTF-8 본문) == text_sha256`을 검사한 뒤에만 상태를 바꾼다. **저장된 원래 길이와 비교하는 검사는 없다.** 길이는 1,500자 상한만 확인한다.

`@Transactional`은 Spring 빈을 실행기에서 호출하는 **각 `markPendingReady(100)` 배치**에 적용된다. 첫 문서가 준비돼도 두 번째 문서에서 손상이 발견돼 `IllegalStateException`이 나면 해당 배치의 첫 상태 변경도 롤백된다. 이전에 성공한 배치, 수집기의 별도 `save` 트랜잭션, 파일 시스템 저장은 롤백 대상이 아니다. 재실행은 `PENDING` 문서를 다시 검사하지만 **손상을 자동 복구하지는 않는다.** 계속 실패하면 운영자가 원인을 조사해야 한다.

## ③ 후보 512건과 순위: 부하에 대한 정확한 주장

검색어의 문자·숫자 단어를 최대 8개 추출해 `LOWER(c.section_text) LIKE '%word%'`의 **바인딩 인자**로 넣는다. SQL이 종목·기간·버전 조건과 OR 키워드 일치를 평가하고 **최근 접수순으로 정렬한 결과 중 최대 512행을 Java에 반환**한다. Java는 그 후보의 *서로 다른 검색 단어 일치 개수* → 접수 시각 → 문서 ID → 청크 순서로 정렬한 뒤 `topK`(최대 8)를 선택한다.

`LIMIT 512`는 결과 전송과 Java 정렬 건수의 상한이다. `%word%`와 `LOWER(column)`의 **MySQL 전체 스캔을 막거나 DB 쿼리 비용을 고정하지 않는다.** 최신 청크가 512개를 채우면 오래됐지만 관련성 높은 청크는 아예 순위 계산에 못 들어온다. 부분 문자열 매칭·영문 공시와 한국어 질문의 표현 차이도 해결하지 못한다. 규모와 검색 품질은 실제 MySQL 쿼리 플랜·지연과 고정 평가 세트로 측정한 뒤 인덱스/임베딩과 비교한다.

## 검증 결과와 남은 위험

- V3 스키마를 H2 MySQL 모드에 적용한 시험에 종목 분리, 접수·수집 시간 경계, 같은 파일의 두 원문 버전과 최신 `PENDING` 숨김, 손상 해시, 순위를 넣었다. 이번 수정에서는 **Spring 트랜잭션 프록시를 실제로 띄워** 첫 문서 상태 업데이트 뒤 다음 문서 검사 실패 시 두 상태가 `PENDING`인 사례를 추가했다.
- 로컬 `bash gradlew test bootJar --no-daemon`은 Gradle 8.5 배포 파일을 받지 못해 테스트 자체가 시작되지 않았다. `git diff --check`는 통과했다. PR #29의 코드 커밋 `0bdbdc6`에서 Java 21 전체 시험과 실행 JAR 검증 2개, Compose 스모크, Blue/Green 정상·복귀, 스키마 게이트, 이메일 가입 검사가 모두 성공했다. `chat-quality.yml`의 `test` 작업은 `gradlew test bootJar`를 실행하므로 위 롤백 시험도 자동 시험 집합에 포함된다. 후보 이미지 게시·운영 기동·실 SMTP는 조건부 작업으로 건너뛰었다. **이번 기록 커밋의 CI는 별도 확인한다.**
- 실 MySQL의 쿼리 플랜·지연, 실제 SEC→MySQL 수집, 원본 파일 재확인, 30건 검색 평가, 임베딩 비교, LLM 호출·출처 의미 검증, 검토·공개 결과, Kafka와 운영 배포는 아직 미검증/미구현이다. 다음 기능은 검색 기준선의 CI 검증 후 동일 문서에서 임베딩과 비교하고 근거 ID에 묶인 초안·사람 검토를 만드는 것이다. 모델·키·호출 예산이 없으면 유료 LLM 실제 호출은 완료로 세지 않는다.

# Java 근거 스냅샷과 초안 승인 경계 (2026-11-18)

## 시작·변경 파일·추가 기능

- 시작 기준: 원격 main `db9589b`에 #29 검색 PR이 병합된 상태이고 열린 Java PR이 없음을 확인했다. 기존 작업 트리는 그대로 두고 main에서 `feat/java-briefing-publication`을 만들었다. 최신 웹 주간 계획과 Java 제품 방향을 읽었다.
- 변경 파일: [V4 마이그레이션](src/main/resources/db/migration/V4__briefing_draft_review.sql), [BriefingDraftService](src/main/java/com/fitmeet/briefing/publication/BriefingDraftService.java), [통합 성격의 저장·승인 시험](src/test/java/com/fitmeet/briefing/publication/BriefingDraftServiceTest.java), [코드 순서·경계 상세](docs/briefing/java-draft-review.md), 이 Review.md.
- 추가 기능: 내부 생성기가 앞으로 사용할 수 있는 **검색된 근거에 묶인 초안 저장**과 **해시를 확인하는 사람 승인**. 공개 GET은 아직 `BriefingGateway` → Python이며 Java 초안 서비스에 연결되지 않았다. 인증된 리뷰 API·실제 LLM·Kafka도 추가하지 않았다.

## 실제로 호출할 때의 순서와 설계 이유

1. 미래 생성기가 종목·검색어·기준 시각·요약문·인용할 청크 ID 목록을 `create`에 넘긴다. 아직 이 메서드를 호출하는 운영 생성기는 없다.
2. `EvidenceRetriever.search(..., 7, 8)`가 내부에서 실행된다. 종목/시점/버전과 `KEYWORD_READY` 조건을 이미 통과한 이번 검색 결과의 ID만 인용으로 허용한다. 예를 들어 `rag_chunk`에 실재해도 검색 기간 밖이거나 새 `PENDING` 버전 때문에 숨겨진 구버전 청크라면 초안 INSERT 전에 거부한다. 단순 FK만 쓰면 이런 잘못된 인용을 걸러낼 수 없기 때문이다.
3. MySQL `DATETIME(6)`와 일치시키려고 `asOf`를 마이크로초로 정규화하고, 청크 ID 순으로 출처를 고정한다. 종목·시각·요약·각 청크 ID/문서 ID/텍스트 해시/원문 해시/URL/두 시각을 길이 접두사와 함께 SHA-256에 넣어 초안 해시를 만든다. `briefing_draft`와 `briefing_draft_evidence`는 하나의 DB 트랜잭션으로 INSERT한다. FK는 원본 청크와의 연결을, 스냅샷 필드는 그때 검토한 버전의 식별을 맡는다.
4. `approve(id, expectedSha256, reviewer)`는 저장된 요약과 출처를 다시 읽고 해시를 재계산한다. 검토자가 본 해시와 세 값이 같아야 `status='DRAFT' AND content_sha256=?` 조건부 UPDATE를 수행한다. 검토 전 또는 중에 내용이 바뀌었거나 누군가 먼저 승인했다면 실패한다. `latestApproved`도 해시를 다시 확인하고 승인된 행만 돌려준다. **해시가 맞아도 요약의 사실성이나 인용 문장의 의미가 맞는지는 별개**이며 사람이 실제 근거를 보고 검토할 UI·권한은 후속이다.

## 실패·중복·트랜잭션과 검증 상태

- 잘못된 인용/중복 ID·빈 요약은 초안을 남기지 않는다. 초안과 인용 행의 INSERT 중 예외가 나면 해당 서비스 트랜잭션은 롤백된다. SEC 원본 저장이나 다른 배치는 대상이 아니다. 재승인 요청은 DRAFT 상태 검사에서 거절된다. 원본 버전이 뒤늦게 추가되어도 이 초안은 선택 당시의 출처 ID·해시를 보유한다.
- H2 MySQL 모드에서 V3와 V4를 순서대로 적용하고 Spring 트랜잭션 프록시로 PENDING 거부→READY 인용→검토 전 숨김→정확한 해시 승인→재승인 거부와 내용·출처 변조 거부를 검증하는 테스트를 작성했다. 로컬 Gradle 8.5 배포 파일을 다운로드할 수 없어 **아직 실행 성공으로 세지 않는다**. `git diff --check`는 통과했다. 원격 CI와 실 MySQL 마이그레이션 확인 결과는 PR의 커밋별로 이어서 기록한다.
- 인증/권한 있는 검토 진입점, 모델 공급자·키·예산, 구조화 출력/수치 검증, 30건 검색 평가, 실제 문장 대조, 공개 GET 전환, Kafka, 실제 운영 배포는 미구현/미검증이다. 브리핑을 `ready`로 표시하는 사용자 기능을 이번 변경으로 주장하지 않는다. 다음에는 실제 모델의 제한 호출과 초안 포맷·근거 검증을 연결하고, 검토 권한/화면 및 공개 응답 계약을 별도 인수한다.
- 첫 원격 커밋 `8a66209`에서 Java 시험/JAR 게이트가 실패했다. `BriefingDraftService`에 공개 생성자와 시험용 `Clock` 생성자가 함께 있어 Spring이 무인자 생성자를 찾다가 `NoSuchMethodException`이 난 것이 원인이다. 사용하지 않는 두 번째 생성자를 제거해 단일 주입 생성자로 수정했다. 첫 CI의 V4 스키마 게이트는 통과했지만 전체 Java 통과로 해석하지 않는다. 수정 커밋의 원격 게이트를 재확인한다.
- 수정 후 코드가 포함된 `57ffd32` 원격 CI에서는 Java 21 전체 시험·실행 JAR, 후보 이미지 검증, Compose/배포 구성 스모크, Blue/Green 전환·복귀, 스키마 게이트, 채팅·이메일 가입 검사가 모두 성공했다. 이는 합성/CI 환경 검증이며 실 MySQL의 운영 마이그레이션, 실제 SEC 수집, 실 모델 호출, 검토자 인증 및 운영 배포 완료를 뜻하지 않는다. 이 결과를 기록한 문서 커밋의 게이트는 별도로 확인한다.

# Java 근거 기반 LLM 초안 생성 (2026-11-18)

## 시작·파일·새 기능

- 시작 상태: #30은 main `334b6aa`에 병합됐고 열린 Java PR은 없었다. `feat/java-briefing-generation`은 그 main에서 시작했다. 웹 주간 계획과 Java 제품 방향의 Java RAG·사람 검토 경계를 유지한다.
- 바뀐 파일: `build.gradle`과 `application.yml`의 Spring AI OpenAI 스타터·기본 비활성 설정, [모델 포트](src/main/java/com/fitmeet/briefing/generation/BriefingModel.java), [Spring AI 어댑터](src/main/java/com/fitmeet/briefing/generation/SpringAiBriefingModel.java), [생성 흐름](src/main/java/com/fitmeet/briefing/generation/BriefingGenerationService.java), [생성 시험](src/test/java/com/fitmeet/briefing/generation/BriefingGenerationServiceTest.java), [어댑터 시험](src/test/java/com/fitmeet/briefing/generation/SpringAiBriefingModelTest.java), [상세 코드 순서](docs/briefing/java-llm-draft-generation.md), 이 Review.md. 마이그레이션이나 공개 API는 바꾸지 않는다.
- 추가 기능: 내부 호출자가 종목·질의·시점을 주면 실제 Spring AI `ChatModel`로 한 번 요약을 생성할 수 있는 경로다. 기본 앱에는 모델이 없어 호출하면 명시적으로 실패한다. 생성 작업 실행기·검토 UI·공개 조회·Kafka는 아직 연결되지 않아 사용자가 보는 동작 변화는 없다.

## 코드 순서, 설계 이유, 실패 경로

1. `BriefingGenerationService.generate`가 시각을 마이크로초로 정규화하고 `EvidenceRetriever.search(..., 7, 8)`로 최대 8개 근거를 고른다. 0건이면 비용이 드는 모델을 호출하지 않는다. 이 검색은 SEC 접수와 우리 수집 시각, 최신 원문 버전, `KEYWORD_READY` 조건을 따르는 이전 기준선이다.
2. JSON으로 직렬화한 근거 ID·두 해시·접수/수집 시각·URL·본문을 사용자 메시지 데이터로 보내고, 시스템 메시지에서 이 내용의 명령을 무시하고 근거만 쓰도록 지시한다. `SpringAiBriefingModel`은 `ChatModel`이 설정된 경우에만 모델을 호출한다. 호출을 DB 트랜잭션 밖에 놓아 느린 외부 응답 동안 DB 변경 트랜잭션을 열어두지 않는다. 응답 유실/실패 시 공급자 비용이 발생할 수 있으며 DB 롤백으로 이를 되돌릴 수 없다.
3. 응답은 JSON 객체 두 키(`summary`, `citation_ids`)로 제한한다. 중복 키·추가 필드·뒤따르는 텍스트·없는 근거 ID·중복 인용·빈 인용·숫자 포함 문장을 거부하고 초안 INSERT를 하지 않는다. 숫자 제한은 원문 수치/기간/단위를 검증할 코드가 없는 동안 적용한 좁은 정책이다. 인용 ID가 맞아도 문장 의미가 근거와 일치하는지는 아직 사람 검토와 평가가 필요하다.
4. 통과하면 `BriefingDraftService.create`가 같은 시각·검색어로 다시 조회해 모델이 받은 청크가 여전히 적격인지 확인한다. 모델 호출 중 새 `PENDING` 원문이 기존 검색 버전을 숨겼다면 인용이 탈락하고 저장되지 않는다. 재검색 후 V4 초안·근거 INSERT만 한 트랜잭션이다. 저장 성공 상태는 `DRAFT`이지 사용자용 `ready`가 아니다.

## 실제 검증·한계·다음 일

- H2 MySQL 모드 V3/V4와 가짜 모델 출력 시험에 정상 초안·미승인 비공개, 0건 근거의 모델 호출 회피, 가짜/중복 인용, 중복 JSON 키·추가 필드·뒤따르는 텍스트·숫자 등 잘못된 출력 거부, 모델 호출 도중 같은 원문 버전의 새 `PENDING` 수집 시 저장 차단을 추가했다. 별도 Spring AI 어댑터 시험은 역할별 메시지와 모델 미설정 오류를 다룬다. 이 기록 시점 로컬 Gradle 8.5 다운로드는 네트워크 제한으로 실행할 수 없어 원격 PR CI의 전체 시험/JAR 결과를 별도로 확인해야 한다.
- `BRIEFING_CHAT_PROVIDER=none`이 기본이다. 모델을 활성화하려면 키·계정과 비용 한도를 준비한 별도 실행 환경이 필요하다. 실제 유료 호출, 내용 의미·한글 품질·숫자 대조, 30건 고정 근거 평가, 실 MySQL/SEC 종단, 인증된 검토·공개, Kafka, 운영 배포는 이 PR에서 검증하지 않았다. 다음 일은 제한된 실제 모델 호출과 고정 근거 평가, 검토자 인증·공개 조회 연결이다. Kafka는 직접 생성 경로가 검증된 뒤 붙인다.
- 첫 PR CI에서 기존 HTTP/채팅 통합 시험의 앱 컨텍스트 기동이 `BeanCreationException`/`IllegalArgumentException`으로 실패했다. OpenAI 스타터의 채팅·임베딩 외 이미지/오디오/모더레이션 자동 설정도 키 없는 환경에서 활성화될 수 있으므로 해당 모델을 `none`으로 명시해 재검증한다. 실패 상태를 성공으로 기록하지 않는다.
- 수정 코드가 포함된 원격 커밋 `55b3163`의 Java 21 전체 시험·JAR 검증, 후보 이미지 검증, Compose/배포 구성 스모크, Blue/Green 정상·복귀, 스키마 게이트, 채팅·이메일 가입 검사가 모두 성공했다. 따라서 기본 기동 실패는 스타터가 활성화한 사용하지 않는 모델 자동 설정을 명시적으로 끄면서 해소됐다. **실제 OpenAI 키로 모델 호출한 결과는 아니다.** 이 결과를 적은 마지막 문서 커밋의 CI는 별도로 확인한다.

# Learner's High 원본과 실제 구현 대조 (2026-11-19)

- 시작·변경: 사용자 제공 서버 3기 PDF 17쪽을 다시 읽고, 2026-10-27의 제안 문서와 최신 Java main의 구현·시험을 대조했다. [원본 페이지별 구현 표](docs/references/learners-high-implementation-map.md)를 만들고 기존 제안 문서에 연결했다. `AGENTS.md`에 이후 개발마다 이 대조를 남기는 규칙을 추가하고, 현재 제품 방향의 오래된 “Gateway만 구현” 표현을 실제 내부 Java RAG 구현 단계로 갱신했다.
- **Learner's High 대조:** p. 5의 Redis 원자 처리 질문은 종목 채팅 Lua 게시 제한, p. 6의 정합성 질문은 원문/청크 검증·초안 트랜잭션, pp. 7–8의 호출 실패 질문은 Gateway 제한, p. 11의 인증 질문은 STOMP/JWT 경계, p. 12의 마이그레이션 질문은 Flyway·Compose·Blue/Green 게이트, p. 13의 비용·품질 질문은 근거 없는 호출 차단·출력/인용 검증과 연결했다. 각 코드·시험·한계는 대조표에 있다. PDF의 구현을 그대로 옮겼다는 뜻은 아니며 Java Kafka, 실 모델 품질, 운영 부하·복구는 아직 적용 성과로 쓰지 않는다.
- 작업량·검증 범위: 문서와 작업 기준만 변경했다. 새 실행 코드·의존성·DB·배포 변경이나 신규 테스트는 없다. 링크·형식 검사는 아래 작업에서 확인한다. 이후 기능 리뷰에는 직접 대응이 없을 때도 `직접 적용 없음`을 적으며, 적용 상태가 달라진 행만 이 표를 고친다.

# Gemini 모델 공급자 선택지 (2026-11-19)

- **시작:** 원격 main `190af5a`에 #31이 병합됐고 문서 PR #32는 아직 초안이다. 이 변경은 #32 위의 별도 작업 분기로 진행한다. 공개 GET은 Python Gateway, Java 초안 생성은 내부 호출용이며 실제 모델 키·평가 결과는 없다.
- **바뀐 파일·구조:** `build.gradle`에 Spring AI 1.1 Google GenAI 스타터를, `application.yml`에 `GEMINI_API_KEY`·모델·JSON MIME·출력 상한 설정을 추가했다. 기존 `BRIEFING_CHAT_PROVIDER=none` 및 OpenAI 설정을 유지한다. [생성 경계 문서](docs/briefing/java-llm-draft-generation.md)를 갱신하고 [Learner's High 개발 대조](docs/references/learners-high-development-log.md)와 [포트폴리오용 근거](docs/portfolio/java-rag-briefing-evidence.md)를 분리했다. `AGENTS.md`에도 둘의 갱신 규칙을 적었다.
- **설계 이유·기능:** `BRIEFING_CHAT_PROVIDER=google-genai`로 명시적으로 공급자를 바꿔 같은 `ChatModel`·초안 검사를 재사용한다. 기본 기동은 외부 호출 없이 유지한다. JSON MIME을 요청해도 JSON/인용 검사는 Java에서 계속 수행한다. 실험 전에 모델 이름·키·무료 한도와 데이터 정책을 확인한다.
- **Learner's High 대조:** p. 13의 모델 비용과 결과 품질 비교 질문에 맞춰 공급자 전환 경계를 준비했다. 실제 두 모델의 품질·가격을 비교했다고 주장하지 않는다. 원본의 기술을 복제한 것도 아니다.
- **검증·한계:** 가짜 키를 쓴 [Gemini 공급자 컨텍스트 시험](src/test/java/com/fitmeet/briefing/generation/GeminiProviderContextTest.java)을 추가했다. 로컬 `bash gradlew test bootJar --no-daemon`은 Gradle 배포 파일 다운로드가 네트워크 제한으로 실패해 시험을 시작하지 못했다. 이번 PR의 원격 Java 전체 시험·JAR 및 Compose/Blue/Green 결과를 따로 확인한다. API 키가 없어 실제 Gemini 응답·지연·비용·한글 품질·문장/근거 의미 일치, 인증된 검토·공개 조회, Kafka는 미검증이다. 실행 코드의 생성·저장 규칙과 DB 마이그레이션은 바꾸지 않았다.
- **원격 확인:** PR #33의 코드 커밋 `8b542f2`에서 Java 전체 시험/JAR, 후보 이미지, 첫 배포 스택, Compose 인수, Blue/Green 전환, 스키마 게이트, 이메일 가입의 일곱 워크플로가 모두 성공했다. 이는 가짜 키로 앱 컨텍스트가 Gemini `ChatModel`을 선택한 시험과 기본 비활성 기동의 검증이지 실제 Gemini API 통신·품질 검증은 아니다. 이 결과 기록 커밋의 새 게이트는 별도로 확인한다.

# 승인 브리핑 Java 공개 조회 연결 (2026-11-19)

- **시작과 변경:** Java #33 브랜치에서 `BriefingController`의 공개 조회 출처를 `BRIEFING_PUBLIC_PROVIDER`로 선택하게 했다. 기본값은 기존 Python이고, `java`를 설정하면 새 `JavaBriefingPublication`이 `BriefingDraftService.latestApproved`를 읽는다. 설정, 변환기, 출처/비공개 시험, 이 리뷰, 브리핑 설명·러너스하이·포트폴리오 기록을 변경했다.
- **실행 흐름과 이유:** GET은 승인된 DB 초안만 읽고 LLM을 호출하지 않는다. Java 요약 문자열과 숫자 청크 ID를 기존 React의 요약 배열·문자열 인용 ID·출처 목록으로 변환한다. 검증되지 않은 상승/하락 요인은 비워 두고 방향은 판단 보류로 둔다. 원문 링크는 SEC HTTPS 호스트로 제한한다. 1,000자 초과 초안과 잘못된 출처는 실패 상태만 반환한다. 승인된 초안이 없으면 자료 부족 상태다.
- **Learner's High 대조:** p. 6의 DB 정합성과 p. 13의 결과 품질 질문을 공개 응답 경계에 적용했다. 웹의 인용 ID와 검토된 스냅샷을 연결하고 공개 조회의 모델 재호출을 막는다. 이것은 토스 사례의 코드를 재현한 것이 아니다.
- **검증과 한계:** 승인 데이터의 JSON 계약과 미승인·비 SEC 링크 차단을 시험에 넣었다. 로컬 Gradle 다운로드가 차단되어 원격 CI에서 전체 Java 회귀를 확인한다. 실제 SEC 수집·실 Gemini 호출·운영 승인·배포 및 프론트 공개는 별도 인수다. 사람이 의미를 확인할 인증 UI가 아직 없으므로 현재 승인 메서드의 reviewer 인자만으로 운영 검토를 완료했다고 간주하지 않는다.
# 비웹 CAMT 브리핑 운영자 실행 경로 (2026-11-20)

- 시작 상태·작업량: Java main `1b6f819`(#32~#34 병합)에서 시작했다. 사용자 요청의 다음 단계는 실제 SEC 근거에 대해 기존 Java 생성 서비스를 운영자가 실행하고 승인 전후의 공개 조회를 확인할 수 있는 경로다. 이 작업은 새로운 공개 API·Kafka·배포를 포함하지 않는다.
- 변경 파일·구조: [운영자 명령](src/main/java/com/fitmeet/briefing/operator/BriefingOperatorRunner.java)이 `generate` → [초안 생성](src/main/java/com/fitmeet/briefing/generation/BriefingGenerationService.java), `inspect`/`approve` → [저장·승인 서비스](src/main/java/com/fitmeet/briefing/publication/BriefingDraftService.java)를 호출한다. [실행 절차](docs/briefing/java-operator-runbook.md), [동작 시험](src/test/java/com/fitmeet/briefing/operator/BriefingOperatorRunnerTest.java), 제품 방향·AGENTS 및 별도 Learner's High/포트폴리오 기록도 갱신했다.
- 설계 선택: Spring의 `ApplicationRunner`를 `app.briefing.operator.action` 지정 시에만 등록한다. 비웹 실행을 강제하고 SEC run-once와 동시 실행을 거부한다. 생성은 설정된 공급자와 질의가 있어야 실행하고 새 초안을 **DRAFT**로만 저장한다. 열람은 저장된 인용 원문·시각·URL·SHA-256을 대조해 본문을 보여준다. 승인은 검토자가 본 ID·해시를 다시 명시해야 하고, 같은 근거의 원문 메타데이터와 텍스트 해시를 재검사한 뒤 기존 조건부 승인을 호출한다. 공개 GET의 승인 상태 조건은 그대로 사용한다.
- 요청에서 달라진 점·오류: 선행 PR이 이미 main에 병합돼 별도 누적 브랜치 대신 main 기반 작업 브랜치를 만들었다. 처음 `./gradlew` 직접 실행은 실행 비트가 없어 실패했고 `bash gradlew --offline`은 Gradle 8.5 배포 파일이 없어 네트워크 제한으로 로컬 실행이 막혔다. 원격 CI 결과를 이 문서에 추후 기록한다.
- 실제 검증과 한계: H2 통합 시험은 생성→비공개→근거 열람→승인→공개, 중복 승인 거절, 웹 실행·동시 수집 거절, 잘못된 확인값과 원문 손상 시 승인 거절을 검사한다. 운영 DB/SEC/Gemini 호출·사람의 의미 판단·신원 인증·실제 웹 화면은 검증하지 않았다. CLI의 `reviewer`는 서버 접근자가 입력하는 감사값이므로 별도 인증 UI라고 주장할 수 없다.
- Learner's High 대조: 원본 DB/Storage p. 6의 정합성·중복 질문에 맞춰 이미 구현된 DB 조건부 승인 앞에 운영자 원문 재확인을 추가했다([대조표](docs/references/learners-high-implementation-map.md), [별도 대조 기록](docs/references/learners-high-development-log.md)). 원본 AI p. 13의 모델 비용·품질 비교는 이번 변경에 직접 적용하지 않았다. 실제 품질·비용 수치는 없으며 CI 통과도 사람 검토 실증은 아니다.
# CAMT Java 브리핑 프론트 연결 (2026-11-20)

- 시작: main `e990971`(#35 병합)을 기준으로 시작. 기존 Java 승인 결과 GET은 있었지만 종목 목록의 CAMT `briefing=false`로 웹 패널이 숨겨졌다. `BRIEFING_PUBLIC_PROVIDER` 기본값은 Python이며, 실제 공급자 키·SEC 수집·운영 DB·웹 배포는 확인되지 않았다.
- 변경 파일·구조: [InstrumentCatalog](src/main/java/com/fitmeet/instruments/InstrumentCatalog.java)가 Java 공개 모드일 때 CAMT에만 `briefing=true`를 내려준다. [Java HTTP 통합 시험](src/test/java/com/fitmeet/briefing/JavaBriefingHttpIntegrationTest.java)은 목록 노출, 미승인 비공개, 승인된 CAMT의 웹 JSON·SEC 인용·CORS를 확인한다. [한 종목 흐름 시험](src/test/java/com/fitmeet/briefing/CamtBriefingFlowIntegrationTest.java)은 합성 SEC 원문 저장→청크 준비→키워드 검색→가짜 모델 초안→해시 승인→실제 컨트롤러 GET을 한 DB에서 순서대로 호출한다. 다른 종목은 숨긴다.
- 설계 이유: 목록 플래그는 기능 지원 여부이고 실제 게시 여부는 기존 `BriefingDraftService.latestApproved`가 판단한다. Java 모드를 켰어도 승인 초안이 없으면 `insufficient_sources`를 반환한다. 실제 데이터가 없는 상태에서 가짜 ready를 공개하지 않는다.
- 시험·한계: 원격 PR의 Java 21 전체 시험, JAR·후보 이미지, Compose·스키마·Blue/Green 게이트를 확인한다. HTTP 계약 시험의 승인 응답은 합성 저장 객체이고 한 종목 흐름 시험의 SEC 본문·모델 출력도 합성이다. 실제 CAMT SEC/LLM/운영 승인 또는 웹 배포 증거는 아니다.
- Learner's High 대조: DB/Storage p. 6 정합성 질문을 종목 지원 플래그와 검토 상태 분리에 적용했다. [대조 기록](docs/references/learners-high-development-log.md), [포트폴리오 근거](docs/portfolio/java-rag-briefing-evidence.md)에도 확인 범위를 별도 기록한다. 실제 품질·비용·부하 비교는 이번 범위 밖이다.

# CAMT 공개 공급자 배포 설정 (2026-11-20)

- 시작·원인: EC2의 MySQL·Redis·Java·HTTPS가 기동되어 QQQ와 CAMT GET은 HTTP 200이었지만, CAMT 본문은 `pending`이었다. 공개 응답의 기본 공급자 `python`이 선택되고 Compose에서 `BRIEFING_PUBLIC_PROVIDER`를 컨테이너에 전달하지 않는 구조를 코드로 확인했다. 운영 호스트의 실제 브리핑 DB 상태를 직접 조회한 것은 아니다.
- 변경 파일·구조: [단일 Compose](deploy/compose.yaml), [Blue/Green Compose](deploy/compose.bluegreen.yaml)에 동일한 공개 공급자 환경 전달을 추가하고 [예시 환경](deploy/.env.example)은 `python`을 유지한다. [배포 절차](deploy/README.md)는 Java 모드의 `insufficient_sources`와 HTTP 200의 의미를 명시한다. CAMT 종목 목록과 승인된 결과 공개 코드는 위 항목에서 다룬다.
- 이유·기능: 서버 전용 `.env`에서 `java`를 명시할 때만 기존 Java 승인 결과 조회를 선택한다. 초안을 자동 승인하거나 모델 호출을 GET에 연결하지 않는다. `python` 기본값은 기존 배포와 호환한다.
- 검증·한계: PyYAML로 단일·Blue/Green의 세 API 서비스에 공개 공급자 전달값과 기본 `python`을 확인했고 `git diff --check`를 통과했다. 로컬 Gradle 배포 파일 다운로드가 네트워크 제한으로 실패해 Java 전체 시험/JAR은 원격 PR 게이트에서 확인해야 한다. 실제 EC2의 `.env` 수정·재배포, SEC 수집, Gemini 호출, 사람이 근거를 대조한 승인, Vercel의 종목 목록 연결은 아직 완료로 기록하지 않는다. 운영에서 `java`만 켜면 초안이 없을 때 `insufficient_sources`가 정상이다.
- Learner's High 대조: DB/Storage p. 6의 상태 정합성 질문을 HTTP 성공과 승인 데이터 성공의 구분에 적용했다. [개발 대조 기록](docs/references/learners-high-development-log.md)과 [포트폴리오 근거](docs/portfolio/java-rag-briefing-evidence.md)에 계획/검증 범위를 분리해 기록한다. 실제 품질·비용 비교는 직접 적용 없음.

# CAMT 수집 후 30일 근거 선택 및 공개 본문 조회 (2026-11-24)

- **시작·작업량:** 원격 main `b962053`과 열린 설정 PR #37을 확인하고 별도 브랜치에서 작업했다. CAMT의 최근 SEC 6-K 접수일은 11월 4일이므로 11월 24일에 새로 수집해도 기본 7일 검색은 해당 문서를 찾지 못한다. 실제 EC2 수집은 서버 접근 권한이 없어 이 변경의 완료 범위가 아니다.
- **바뀐 파일·구조:** `BriefingOperatorRunner` → `BriefingGenerationService` → `BriefingDraftService`의 근거 검색과 저장 전 재검색에 **같은 명시적 lookbackDays**를 전달한다. `BriefingController`/`JavaBriefingPublication`은 Java 공개 모드에서만 `?window=30d`를 허용하고 근거 접수 시각이 요청 기간 안에 있는 승인 결과만 반환한다. [EC2 수집·본문 조회 절차](docs/briefing/java-operator-runbook.md)와 Java 통합·운영자 시험을 추가했다. 기본 7일과 Python 조회 계약은 유지한다.
- **설계 이유·추가 기능:** `fetched_at`이 오늘이어도 공시의 `accepted_at`은 바뀌지 않는다. 운영자가 30일을 지정하면 검색·모델 입력·초안 인용 재확인까지 같은 기간을 쓰며, 승인 후 `30d` 조회는 접수일 기준 `stale`을 표시한다. 7일 요청에는 오래된 결과를 숨긴다. 실제 수집은 별도 비웹 프로세스로 수행하며 SEC 원문 파일을 서버 영속 디렉터리에 저장하고 DB 청크를 읽는다.
- **요청에서 달라진 점·오류:** 앞서 새 수집을 불가능하다고 설명한 것은 잘못이었다. 수집은 가능하지만 7일 브리핑 생성과는 별개다. 저장 전 재검증에 남은 하드코딩 7일도 함께 수정했다. 프론트 연결·공개 최근 자료 여부는 이 단계에 포함하지 않는다.
- **시험·미검증:** 20일 전 접수·방금 수집한 합성 CAMT 문서에 대해 기본 생성은 모델을 호출하지 않고, 명시적 30일 생성은 DRAFT만 저장하며, 승인 전·7일 조회는 비공개이고 승인된 30일 응답만 `ready`·`stale`·SEC 인용을 내는 통합 시험을 추가했다. 로컬 Gradle 8.5 배포 ZIP 다운로드가 네트워크 제한으로 실패해 Java 전체 시험·JAR는 원격 CI 결과를 확인해야 한다. 실제 SEC 수집·Gemini 호출·사람 승인·운영 API 응답은 아직 실행하지 않았다.
- **Learner's High 대조:** 원본 DB/Storage p. 6의 정합성 질문을 공시 접수/수집 시각과 초안 재검증의 동일 기간 적용에 연결했다. [구현 대조표](docs/references/learners-high-implementation-map.md)와 [별도 개발 기록](docs/references/learners-high-development-log.md)을 갱신했다. 원본이 CAMT 30일 규칙을 제시한 것은 아니다. [포트폴리오 기록](docs/portfolio/java-rag-briefing-evidence.md)은 합성 시험까지만 완료형으로 쓴다.

# CAMT 운영 SEC 수집을 GitHub Actions·SSM으로 실행 (2026-11-24)

- **목표·시작:** 원격 main `b962053`, 열린 Java PR #37·#38, 제품 방향과 웹 주간 계획을 확인했다. 사용자 요청은 운영 터미널에 긴 수집·SQL 명령을 매번 입력하지 않고 CAMT 원문과 청크 본문을 반복 확인하는 것이다. 기존 SSM 사전 점검은 고정 상태값만, ECR 후보는 별도 DB만 다룬다.
- **구조·바뀐 파일:** [워크플로](.github/workflows/camt-sec-ingest.yml)는 `main`의 수동 실행에서만 OIDC 역할을 받아 [고정 SSM 문서](deploy/camt_ingest/render_document.py)를 해시·버전으로 지정한다. [별도 IAM 템플릿](deploy/camt_ingest/render_stack.py)은 대상 문서·인스턴스로 `SendCommand`를 제한한다. [서버 작업](deploy/camt_ingest/run.py)은 CAMT 30일 수집 후 기존 운영 MySQL의 `KEYWORD_READY` 청크 한 건을 읽고 [호출자](deploy/camt_ingest/send.py)는 엄격한 JSON 결과만 공개한다. [설정·반복 절차](deploy/camt_ingest/README.md)와 [시험](deploy/test_camt_ingest.py)을 추가했다.
- **이유·기능:** 기존 읽기 전용 SSM 역할을 임의 셸 실행에 재사용하지 않는다. SEC 연락처는 서버의 권한 제한된 `.env`에서 읽고 GitHub에 비밀값을 전달하지 않는다. 원문 파일을 서버의 지속 경로에 저장하고 Java의 기존 무결성·중복 검사를 재사용한다. SSM/GitHub 로그에는 1,000자 이하의 공개 SEC 본문과 메타데이터만 남긴다. 동시 실행을 GitHub와 호스트 양쪽에서 차단한다. LLM 호출·승인·트래픽 전환은 없다.
- **사용자 요청과 다른 부분·제약:** 첫 AWS CloudFormation 역할·SSM 문서와 GitHub 환경, 서버 `SEC_USER_AGENT`는 계정 소유자가 한 번 설정해야 한다. 그 뒤 반복 실행은 Actions 버튼으로 처리한다. 아직 정기 스케줄은 첫 운영 성공 전 추가하지 않았다. 이 실행은 프론트 공개 브리핑이 아니다.
- **시험·미검증:** Python 단위 6건은 환경 권한, 고정 명령, CAMT 출처와 출력 범위, IAM 분리, SSM 해시·응답 확인, 로컬 모의 실행을 통과했다. `git diff --check`를 확인했다. 실제 AWS 역할/문서 생성, EC2 SSM 실행, SEC/운영 MySQL 수집과 본문은 미검증이다. 원격 PR CI를 별도로 확인해야 한다.
- **Learner's High 대조:** DB/Storage p. 6의 무결성·중복 질문을 기존 Java DB 검사 재사용과 고정된 수집 결과 확인에 적용했다. [대조 기록](docs/references/learners-high-development-log.md)과 [포트폴리오 근거](docs/portfolio/java-rag-briefing-evidence.md)를 분리했다. 원본에 SSM/Actions 구현이 있었다고 주장하지 않는다.

## 2026-11-26 로컬/CI 이미지의 ECR digest 배포

- 문제: 단일 운영 Compose의 build가 EC2에서 매번 이미지를 만들었고, 실제 실행 이미지를 커밋·불변 레지스트리 버전과 연결하지 못했다. `compose.yaml`은 필수 API_IMAGE만 실행하고 빌드는 CI 전용 `compose.smoke.yaml`로 이동했다. 시험 환경과 `.env.example`도 갱신했다.
- 호출 흐름: `deploy/image_release.py publish` → 최신 main/깨끗한 checkout 확인 → git archive 기반 amd64 Buildx → 같은 이미지의 격리 MySQL/Redis health·채팅 스모크 → immutable ECR 태그 push → digest/커밋 release.json. `deploy --host` → SSH 표준입력 manifest → 서버 apply → 현재 healthy 이미지 ID 보관 → digest pull/라벨 확인 → API만 교체·health 대기 → 실행 ID 대조 → Nginx reload → .env와 이력 저장. 실패 시 보관한 이미지 복귀와 .env 재선택을 시도한다.
- 설계 이유: 기존 ECR 후보 저장소·EC2 IAM 역할을 재사용한다. 로컬과 CI의 출력이 같은 manifest이므로 CI 검증 이미지도 재빌드 없이 승격한다. tag는 사람용 이름, digest는 실행 버전 식별자로 사용한다. 새 자동 운영 스케줄·원격 임의 shell·비밀값 업로드는 추가하지 않았다.
- 사용자 요청 반영: 로컬 PC의 두 명령으로 publish/deploy를 수행하고 서버에서 반복 build하지 않는다. Docker Desktop 사용자는 WSL에서 동일 CLI를 사용한다. 상세 최초 설정·복귀·개념 질문은 [릴리스 안내](deploy/image-release.md)에 있다. 학습용 결함 PR #40은 포함하지 않았다.
- 검증: 배포 Python 시험 53개가 로컬에서 통과했다. 운영 설정·CI overlay 검사, 실제 Java/Compose는 PR CI로 확인한다. 실제 ECR 업로드·EC2 교체·외부 HTTPS는 미실행이다. Docker 이미지 복귀는 DB/Flyway rollback이 아니며 단일 API 교체에는 짧은 중단이 가능하다.
- Learner's High 대조: 테스트·마이그레이션 p.12의 검증/전환 질문을 이미지 승격·실패 복귀 시험으로 확장했다. ECR digest 설계 자체를 원본에서 가져왔다고 주장하지 않는다. 이미지 공급망 운영 실증·무중단 성과는 아직 없다.


2026-12-01 운영 인수 보충: [현재 리뷰의 실행 결과](docs/reviews/java-only-publication-runtime-review.md)에 CI 수치, 합성 웹 계약, ECR/SSM 실제 배포, HTTPS 제한 원인과 승인 후 해결, DB 보존 및 미검증 범위를 기록했다. 실 Gemini/사람 승인 ready 검증은 키 설정 후 진행한다.

## 2026-12-01 실제 비웹 수집 시작 실패 수정

- 운영 설정 파일의 권한 600, Gemini 키 입력, SEC 연락처 형식과 모델 목록 API 인증 성공을 비밀값 출력 없이 확인했다. 실제 공시 수집은 웹 보안 설정이 비웹 컨텍스트에서도 활성화되어 CorsConfigurationSource를 요구하면서 실패했다. 모델 키나 SEC 네트워크 실패로 오인하지 않는다.
- SecurityConfig를 Servlet 웹 컨텍스트에 한정하고, 비웹 main은 운영자/수집 runner 완료 후 컨텍스트를 닫는다. 웹의 인증/권한/CORS 규칙은 동일한 회귀 시험으로 확인한다.
- 전체 비웹 Spring Boot 컨텍스트 회귀 시험과 격리 MySQL/Redis를 사용하는 실제 운영 이미지의 비웹 시작/종료 검사를 추가했다. 후자는 SEC·모델 호출 없이 제한 시간 내 종료를 요구한다. 원격 결과와 실제 수집 재실행은 후속 기록 대상이다.
- BM25/벡터에 관한 사용자 지적을 코드와 대조해 [검색 개선 범위](docs/briefing/hybrid-retrieval-next.md)에 기록했다. 현재 LIKE/512 후보/단어 수 정렬은 제한된 기준선이다. 검색 기술 추가·새 서버 도입이나 품질 개선을 완료했다고 주장하지 않는다.
- Learner's High 대조: p.12의 실제 연결 검증을 mock 운영자 단위 시험에서 전체 비웹 컨텍스트와 운영 이미지 프로세스 시작/종료로 확장했다. p.6의 원문 버전/시각/승인 정합성을 향후 검색 색인 전환에서도 보존하도록 계획했다. BM25/RRF를 원본 자료의 구현으로 귀속하지 않는다.
## 2026-12-01 실제 수집·모델 출력 계약 보충

- 비웹 수정 이미지 f97cd3d3 digest의 ECR/SSM 배포와 외부 HTTPS 인수가 성공했다. Java 실제 수집으로 CAMT 공시 1건과 청크 184건이 KEYWORD_READY에 저장됐다. 접수일은 11월 4일이며 실제 수집은 12월 1일이다. 웹 #19는 7/30일을 명시적으로 선택하고 저장 당시 조회 기간을 보존한다.
- Gemini 모델 목록 인증과 실제 생성 호출은 성공 경로까지 도달했지만 첫 생성 결과는 기존의 공백/길이/숫자 통합 검증에서 거부돼 초안이 저장되지 않았다. 원문 반환값을 기록하지 않아 세 원인 중 하나로 단정하지 않는다. 공개 상태는 자료 부족으로 유지됐다.
- 모델 지침에 기존 숫자 금지 정책과 공개 1000자 한도를 명시했다. 보고된 사실과 경영진 전망도 구분하게 한다. 파서의 생성 한도를 공개 계약과 일치시키고 거부 이유를 본문/비밀값 없이 분리했다. 1001자 미저장/1000자 DRAFT 경계 회귀를 추가했다. 의미 검증과 사람 승인, 실제 재호출 결과는 별도로 확인한다.
- Learner's High 대조: p.12 실제 연결에서 드러난 생성/공개 계약 불일치를 경계 시험으로 고정했다. p.13 품질 질문은 실제 모델 호출의 형식 통과와 사람이 확인하는 내용 품질을 구분하는 데 적용했다. 검증 거부를 공개 성공으로 세지 않는다.
## 2026-12-01 실공시 Gemini 초안 검토 대기

- #45의 main 소스 b611c4ab874c979fb9582c4319873363767f3509, ECR digest sha256:954bb76a810881792448f9ca96b4a320a8b4df8cd471c87bcee4169cb82f9e1d가 게시·운영 배포·외부 HTTPS/CORS 인수를 통과했다. 실행: 게시 46587959556, 배포 46588389594. 서버 소스 빌드는 하지 않았다.
- 실제 수집한 CAMT 공시 1건/184청크를 근거로 Gemini가 DRAFT 1을 생성했다. 기준 시각은 2026-12-01T06:11:43.706831Z, 근거 접수는 11월 4일이다. Java inspect의 원문 텍스트 해시/메타데이터 검사가 정상 종료했고 인용 청크는 17,21,27,28,34,35,36,37이다. 동일 공시 1건의 8청크이며 독립 출처 8건이 아니다.
- 정확한 내용 해시: f9cb4d6656e62c6f139e01b555db0bb0bfa778fd9dbc472e6145a1a72355a40b. 보고된 매출·총이익·영업이익 증가와 경영진 전망을 인용 청크 및 SEC 원문과 대조했다. 공개 결정은 사용자의 본문 검토/승인 전까지 실행하지 않는다.
- 실제 DRAFT가 있는 상태에서도 공개 7/30일 API는 본문 없는 insufficient_sources였다. 공개 웹의 두 화면에서도 실제 30일 GET/기간 보존/본문 비공개를 확인했다. 승인 후 ready 본문·저장 사본의 실제 인수는 남아 있다. Java 108건(실 Redis 포함, 생략 0), 웹 단위 33/브라우저 22건과 빌드/dist/routes가 성공했다.
- 현재 LIKE 한계의 실제 사례는 184청크에서 revenue 부분 문자열 16건, 한글 매출 0건이다. 단순 키워드 대응 확인이며 검색 정확도/성능 벤치마크로 표현하지 않는다. BM25·다국어 벡터·RRF와 동일 세트 평가 계획은 docs/briefing/hybrid-retrieval-next.md를 따른다.
- Learner's High 대조: p.6의 승인/원문 정합성과 p.12의 환경 연결 확인을 실제 SEC→Java→MySQL→Gemini→DRAFT까지 실증했다. p.13 품질 판단은 형식 통과와 사람의 의미 검토를 구분한다. 아직 사람 승인 공개 성공이나 BM25/벡터 도입으로 기록하지 않는다.

## 2026-12-01 검색 기술 한계 극복 실행안

- 변경 파일: docs/briefing/hybrid-retrieval-next.md, 이 리뷰와 별도 Learner's High 기록·포트폴리오 근거. 사용자 요청에 따라 기존 후속 개요를 구현 작업 카드·평가 기준까지 구체화했다. 검색 코드·운영 설정·초안 승인 상태는 변경하지 않았다.
- 확인한 한계: LIKE 부분 문자열/단어 개수 정렬, 최근 512개 후보 제한, 한영 언어 차이, 표 헤더/인접 문맥 단절 가능성. 실제 단어 포함 건수를 검색 정확도로 간주하지 않는다.
- 선택안: MySQL 기준 저장소 유지, OpenSearch에서 BM25/벡터 검증, Java 임베딩 어댑터·RRF 결합·DB 적격성 재검증. Python 서비스 재연결은 없다. 공개 GET은 승인 데이터만 읽는다.
- 완료 기준: 실제 정답 세트에서 네 전략의 Recall/nDCG·오답/근거 부족·시점 누출·비용/자원을 비교한다. 목표 수치는 제안이며 미달성이다. 청크 개선·질의 확장·재정렬은 독립 실험으로 분리한다. 향후 목표가 수치는 구조화 데이터로 검증한다.
- 검증 범위: 현재 코드 및 공식 문서 대조, 문서 변경/공백/로컬 링크 확인. 이번 변경은 문서만이므로 Java 전체 시험을 새로 실행하지 않는다. OpenSearch/임베딩/RRF 구현·검색 품질 실증·운영 배포는 미실행이다.
- Learner's High 대조: p.6 정합성, p.12 실제 연결, p.13 품질 질문을 계획에 적용했다. 새 운영 실증이 없어 원본 구현 대조표의 완료 상태를 올리지 않는다. BM25/RRF를 원본 기술로 귀속하지 않는다.

## 2026-12-01 OpenSearch 검색 도입

- 사용자 결정으로 OpenSearch를 확정했다. EvidenceSearch/EligibleEvidenceStore와 OpenSearch HTTP·Gemini 임베딩·RRF·불변 색인 어댑터, 격리 Compose/실엔진 CI를 추가했다. 상세 작업 카드와 미검증 경계는 docs/briefing/opensearch-operator-runbook.md.
- 생성 서비스는 검색 결과를 한 번만 모델에 전달한다. 초안 저장은 전달된 근거와 DB를 대조하고 원자적으로 기록하며 외부 검색/모델 호출을 저장 트랜잭션에서 제거했다. 기존 LIKE는 비교 기준선으로 유지하고 검색 장애 시 자동 fallback하지 않는다.
- 초기 범위는 종목/분석시점/기간별 최대 2만 청크의 고정 세대다. 색인 완료 전 공개하지 않고 수집본 변경·해시 불일치를 차단한다. 실제 Gemini 다국어 검색 품질, 정답 세트 평가와 검색 서비스 운영 배치는 아직 미검증이다. 기존 CAMT 초안 1을 승인하지 않았다.
- 검증: 로컬 Java/Docker가 없어 실제 Java 21·Redis·검색 엔진 시험은 원격 CI에서 실행한다. actionlint와 diff 공백 검사 통과. 실제 엔진 시험의 벡터는 합성이며 의미 검색 품질 성과가 아니다. 원격 결과는 후속 기록한다.
- Learner's High 대조: p.6의 DB/파생 색인 정합성, p.12의 실제 서비스 연결 회귀, p.13의 모델 품질/형식/비용 분리 질문을 적용한다. BM25/RRF 구현을 원본에서 가져왔다고 주장하지 않는다.

2026-12-01 OpenSearch 첫 원격 결과: 실제 OpenSearch 3.10.0 CI(46610173764)에서 3건, 실패/오류/생략 0건을 확인했다. BM25의 기존 512개 밖 근거 회수, 합성 벡터/RRF→미승인 Java 초안, 원문 변조/준비 중 수정본 차단이다. 실제 임베딩 품질·운영 배치는 검증하지 않았다. Spring 전략 선택과 인용 INSERT 실패 시 초안 롤백 회귀도 추가해 최종 CI에서 확인한다.

## 2026-12-02 로컬 우선 개발 및 Windows 시험 환경 수정

- 사용자 지시로 로컬 구현/빌드/필요 시험→push/PR/CI→ECR digest/SSM 배포를 AGENTS.md에 고정했다. 운영 콘솔의 즉석 실행기로 제품 개발을 대체하지 않는다.
- Windows 한글 경로에서 Gradle 작업자 실행 인수 파일과 OS 실행기의 인코딩 불일치로 ClassNotFoundException이 발생했다. Gradle 데몬은 file.encoding=COMPAT, Java 소스/시험은 UTF-8로 설정했다. Java 21 Mockito의 동적 attach 실패는 공식 권장 방식의 시작 시 javaagent로 해결했다.
- 관련 시험 12개와 실행 JAR이 로컬에서 통과했다(로컬 로그: 작업 공간 work/tools/local-test-portable.log). 실제 Redis/OpenSearch 전체 시험과 Docker 이미지 빌드는 아직 통과하지 않았다. WSL 3.0.5 설치는 확인했으나 현재 실행 셸은 배포판 접근에서 E_ACCESSDENIED다. 사용자는 Ubuntu 안의 Docker 설치를 확인했다.
- 실제 운영 임베딩은 184청크 중 99청크 저장 후 HTTP 429로 중단됐다. 뒤의 단일 호출은 성공했다. Java 호출 간격 1초, HTTP 429에만 최대 2회/60초 간격 재시도를 추가하고 시험했다. 공급자 일일 한도를 해결하거나 분산 제한을 구현했다고 주장하지 않는다. 미완성 색인은 ready가 아니며 초안 승인/공개를 실행하지 않았다.
- deploy/local/verify.ps1 및 verify.sh는 격리 Redis/OpenSearch, 전체 Java/검색 시험·생략 0 검사와 선택/필수 로컬 이미지 빌드를 연결한다. Ubuntu 스크립트는 고정 Java/Gradle 컨테이너를 사용한다. 배포 전 실제 실행 결과를 확인한다.
- Learner's High 대조: p.12 환경·실연결 검증과 p.13 형식·실자료 품질 구분을 적용했다. 로컬 단위/DB 시험 성공을 전체 통합/운영 품질 성공으로 표현하지 않는다. BM25/RRF 및 Windows 인코딩 해결법을 원본의 구현으로 귀속하지 않는다.

2026-12-02 로컬 실엔진 보충: 사용자가 실행한 Ubuntu 검증은 Redis/OpenSearch 준비 이후 gradlew의 CRLF로 시험 시작 전에 실패했다. .gitattributes로 gradlew/셸 LF를 고정하고 기존 파일도 정상화했다. 이후 Windows Java가 Ubuntu loopback의 Redis/OpenSearch를 사용한 전체 test 114건과 opensearchTest 및 JAR이 성공했다(work/tools/local-full-validation.log). JUnit 개별 합계와 로컬 Docker 이미지 빌드 결과를 확인한 뒤 push한다. 이 기록은 아직 로컬 이미지 빌드/CI/실자료 재생성 성공을 뜻하지 않는다(p.12 환경 재현).

2026-12-02 로컬 최종 검증: Ubuntu Docker의 build/local-validation.log에서 LOCAL_VALIDATION_PASSED를 확인했다. Java 114건·실제 OpenSearch 3건 모두 실패/오류/생략 0, JAR과 shockgraph-api:local-validation 이미지 빌드 성공이다. 로컬 manifest list sha256:9a999b118d0959394940a0374f603057a8503312e28e69b96b77c6ce943fad2f. Windows 동일 시험·JAR도 통과했다. p.12의 환경 연결을 로컬에서 추가 실증했다. CI/ECR 게시·운영 재색인·Gemini 초안 생성은 다음 단계이며 성공으로 선기록하지 않는다.

## 2026-12-02 OpenSearch 실공시·Gemini 초안 인수

- 로컬 Windows/Ubuntu에서 Java114·실제 OpenSearch3건, 실패/오류/생략0 및 JAR·Docker 이미지 빌드가 성공한 뒤 #47을 push·검사·병합했다. main 219338489696aac44625996629700168999b049e, ECR sha256:1b81eb91a3b385cdaa64a5762bbe0377942fb1222311d28e5ecd51f648e5df06. 게시46821969726, 기존 SSM 운영 배포/외부 HTTPS46822524907 성공.
- 배포한 같은 digest의 Java 비웹 명령으로 실제 CAMT 공시184청크 전체의 gemini-embedding-001/768차원 색인에 성공했다. 새 고정 세대 sg-briefing-camt-20261202061148, asOf 2026-12-02T06:11:48.784858Z, 30일 범위. 이전 99청크 미완성 세대는 보존했고 ready로 바꾸지 않았다.
- 한국어 질의의 BM25/벡터/RRF→실 Gemini→MySQL DRAFT2가 생성됐다. Java inspect가 인용 원문·해시·메타데이터를 검사하고 EXIT0으로 종료했다. 내용 SHA256 df40df572f58624cda1ca49a63c17956f4723470db42f9801400556cb9706357, 청크17,18,27,28,34,130,135. 같은 SEC 공시 한 건이며 독립 출처7건이 아니다.
- 원문: https://www.sec.gov/Archives/edgar/data/1109138/000117891326005000/zk2636329.htm . SEC접수11월4일, 시스템수집12월1일이다. 새 공시/7일 자료로 표시하지 않는다. 생성 후 실제 공개7/30일 API는 HTTP200·insufficient_sources·본문없음·정상CORS로 미승인 비공개를 유지했다.
- 내용 검토: 원문의 실적·전망은 대조했으나 sales pipeline을 '판매망'으로 옮긴 표현은 영업 기회 파이프라인의 의미를 충분히 전달하지 못한다. 문장도 실적과 경영진 전망을 더 명확히 나눌 여지가 있다. 실제 연결 인수 성공과 공개 품질 합격을 구분하며 DRAFT2는 승인하지 않았다. 고정 질문 세트의 Recall/nDCG·비용 비교나 정기 자동생성은 이번 성과가 아니다.
- SSM실행: 색인 d61d1786-8c87-476a-ae15-243269c4086d, 생성78a32f84-7cde-4cbc-8f27-dbb028bc6b30, inspect bc45d62f-60fb-4b57-acab-9d4e3a3b5591 모두 Success. 운영 키는 서버 보호 설정에서 일회성 작업으로만 전달했다.
- Learner's High 대조: p.6의 DB/색인/원문 정합성과 p.12의 실제 연결을 SEC→임베딩→검색→Gemini→DRAFT까지 추가 실증했다. p.13에서 형식 통과·실연결·사람이 판단하는 문장 품질을 구분했다. 검색 개선율·자동승인·운영 복구 시험으로 과장하지 않는다.

## 2026-12-02 CAMT 브리핑 번역 품질 수정

- 바뀐 파일·구조: `BriefingGenerationService`의 모델 지침에서 실적과 경영진 전망을 분리하고, `sales pipeline`을 영업 파이프라인/진행 중인 영업 기회로 명확히 했다. 모델 응답이 같은 근거를 `판매망`으로 번역하면 저장 전에 거부한다. `BriefingGenerationServiceTest`에는 실제 오류 문구를 재현한 거부·정상 문구 저장 시험을 추가했다.
- 설계 이유·기능: DRAFT2의 실제 SEC 원문은 `order backlog and sales pipeline`인데 번역이 수주 잔고와 판매망이었다. 원문에서 기존 주문과 장래 영업 기회가 다른 개념이므로, 잘못된 요약을 새 초안으로 저장하지 않게 했다. 수치 금지·길이·인용 검증과 사람 검토는 유지한다.
- 요청에서 달라진 점·오류: 기존 DRAFT2와 내용 해시는 수정하지 않는다. 새 모델 결과는 별도 초안으로 생성하고 원문과 비교한다. 이 단어 검사는 알려진 오역만 막으며 전체 의미 품질을 보장하지 않는다.
- 시험·미검증: 분리된 로컬 Windows Java 21 빌드에서 전체 115건·실제 OpenSearch 3건, 실패·오류·생략 0 및 JAR이 통과했다(`work/tools/briefing-wording-isolated-validation.log`). 첫 시험은 합성 검색어 불일치, 두 번째는 OpenSearch 시험 주소 누락, Ubuntu Docker 시험은 Windows와 출력 폴더 동시 사용으로 XML 쓰기 실패했다. 이 세 실행을 성공으로 세지 않는다. 로컬 Docker 이미지 재검증, PR CI, ECR/SSM, 실자료 재생성·원문 대조는 별도 확인한다.
- Learner's High 대조: AI p.13 품질 질문에 실제 모델 오역을 회귀 사례로 연결했다. 모델 출력의 JSON/인용 형식 통과와 문장 의미 품질은 별개로 판단한다. 원본이 이 금융 용어 규칙을 제시한 것은 아니다.

## 2026-12-03 CAMT 새 초안 DRAFT3 실자료 인수

- 바뀐 파일·구조: 이 리뷰와 별도 Learner's High 기록·포트폴리오 근거를 실제 실행 결과로 갱신했다. 제품 코드는 PR #49에 포함된 생성 지침·오역 거부 검사를 그대로 사용한다. 상세 문장·해시·실행 ID는 작업 공간의 `outputs/shockgraph-camt-draft-3-review.md`에 기록했다.
- 설계 이유·추가 기능: #49 CI의 적용 검사 전부 통과 후 main `fa3f33487858fd48774f94341e1a2f79821755a6`을 ECR digest `sha256:d014312e7450a29f35752504d88f1d34f799ab1be634a20fadb0ce2acf57413b`로 게시·SSM 배포했다. 기존 184청크 고정 색인을 같은 기준 시각·30일 범위로 읽어 Gemini DRAFT3를 새로 생성했다. 기존 DRAFT2는 수정하지 않았다.
- 실제 결과·원문 대조: DRAFT3 해시 `4346c885d39da2c38a9b203f2e5136e1b19ef39a7c8586e83badd2eef7c7c449`, 인용 28·34. 같은 CAMT 6-K 한 건의 두 청크이며 독립 출처 두 건이 아니다. SEC 원문의 전년 동기 대비 매출 성장과 경영진의 수주 잔고·sales pipeline 기반 전망을 각각 다른 문장으로 옮겼다. '판매망' 오역은 사라졌다. 첫 문장의 정보량은 숫자 금지 정책 때문에 낮다.
- 시험·미검증: 로컬 Windows Java 115건·실제 OpenSearch 3건·JAR, #49 적용 CI, 이미지 게시 46999596784, 운영 배포 47000265750 성공. SSM 생성 `5e616dee-858a-4058-b685-fd5b7331b469`과 Java inspect `3e7628aa-ee5e-47d1-b32a-88a6cb0b3135` 성공. 생성 후 공개 30일 API는 HTTP200·`insufficient_sources`·본문 없음·정상 CORS다. 로컬 Ubuntu Docker 재검증은 공유 출력 폴더 XML 쓰기 실패로 미통과다. 승인·웹 ready 종단, 전체 검색 품질·비용은 미검증이다.
- Learner's High 대조: p.6의 원문/초안 해시 정합성, p.12의 로컬·CI·운영 연결, p.13의 오역 수정 후 실제 모델 내용 대조를 각각 구분해 검증했다. 모델의 모든 의미 오류를 자동으로 걸러낸다고 주장하지 않는다.

## 2026-12-03 브리핑 수치·맥락 복원

- 바뀐 파일·구조: [상세 리뷰](docs/reviews/briefing-source-backed-numbers-review.md)에 토스증권 공개 안내와 SEC 원문 대조, `BriefingGenerationService` 지침, 새 `SourceNumberGuard`, `BriefingDraftService` 생성 시각 전달, `JavaBriefingPublication` 응답 및 회귀 시험을 기록했다.
- 설계 이유·추가 기능: 기존 전면 숫자 금지가 CAMT의 매출 규모와 전망을 없앴다. 인용 청크의 수치·통화·퍼센트 표현과 비교해 자료에 없는 수치, 매출 값을 생략한 초안을 저장 전 거부한다. 실제 `created_at`을 웹의 `generated_at`에 제공한다. 승인 해시·사람 검토 경계는 유지한다.
- 사용자 요청에서 달라진 점·한계: 기존 승인 DRAFT3는 자동 수정하지 않는다. 후속 생성은 별도 미승인 초안이다. 숫자 문자 일치는 기간·지표 귀속의 의미 정확성이나 독립 출처 확인을 보장하지 않는다. 토스증권의 실제 모델·내부 기술을 복제했다고 주장하지 않는다.
- 시험·미검증: 로컬 관련 Java 시험 15건과 JAR이 통과했다. 첫 전체 Windows Java 시험 107건 중 Redis 서비스 부재로 2건 실패해 통과로 세지 않는다. Ubuntu Docker의 격리 Redis/OpenSearch에서 전체 Java 117건·OpenSearch 3건, 실패·오류·생략 0, JAR·로컬 Docker 이미지 빌드 및 `LOCAL_VALIDATION_PASSED`를 확인했다. CI·ECR/SSM·실 Gemini 새 초안과 원문 대조는 완료 후 갱신한다.
- Learner's High 대조: 원본 AI p.13의 형식과 실제 정보 품질 구분을 이번 숫자 누락 문제에 적용했다. p.6 출처 정합성은 인용 청크의 수치 문자 검증에만 적용했고, 사람의 의미 검토를 대체하지 않는다.

## 구조화 수치 추출과 인사이트 공개 경로 2026-12-03

- 시작: 원격 main 18a43a76, 열린 PR 없음. 기존 gradlew·deploy/candidate 두 셸 파일의 미커밋 변경을 보존하고 이번 커밋에서 제외한다. 웹 PR #20의 구조화 계약을 기준으로 개발했다.
- 변경 파일·구조: briefing/insight에 FinancialFact/Extractor, StructuredInsightService/Controller/Operator를 추가했다. V5는 기존 원문을 참조하는 신규 structured_insight 테이블이다. SecurityConfig/AuthRateLimitConfig에 신규 공개 GET만 보안·CORS 규칙을 추가했다. v1 요약 경로는 유지한다.
- 설계 이유: 텍스트에 같은 숫자가 있다는 검사로는 기간·단위·GAAP/사업부를 확인할 수 없다. iXBRL 문맥 및 CAMT의 명시적 실적 문장에서 BigDecimal facts를 만들고, 모델 설명과 분리해 표 값을 서버가 제공한다. 지원하지 않는 단위·사업부·표 형식을 추측하지 않는다.
- 추가 기능: 원문 버전 지정 생성, highlights/guidance/risks와 fact/evidence 참조, 원문 해시 검증, 해시 조건부 승인, 미승인/없는 ID 동일 404, 승인 고정 상세·목록, 날짜 경과 후 조회, no-store와 허용 Origin 제한. 조회·승인은 모델을 재호출하지 않는다.
- 오류·수정: 첫 iXBRL 시험에서 Jsoup의 콜론 CSS selector가 파싱 실패했다. 숨김 조상 태그를 직접 확인하도록 수정했다. 익명 쓰기 요청의 기대 HTTP 상태를 실제 인증 정책의 401로 맞췄다.
- 로컬 검증: 신규 수치·생성/승인/공개·실보안/CORS 시험 9개와 JAR이 먼저 통과했다. 추가한 영업이익/현금흐름 시험 포함 10개 최종 실행은 결과 확인 후 보충한다. 전체 Redis/OpenSearch·Docker 검증은 현재 도구의 WSL E_ACCESSDENIED와 Windows 포트 미노출로 아직 미완료다. 성공으로 계산하지 않는다.
- 내용/운영 한계: 합성 SEC형 입력과 모델 응답의 실행 시험이다. 실제 전체 CAMT/SPCX 문서·Gemini 생성은 미실행, 내용 승인과 실제 사용자 공개는 미완료. generic HTML 표·사용자 정의 사업부/KPI·EPS 분모·숫자 전망·자동 job/중복 제거는 미지원이다. 기존 OpenSearch 검색은 유지하지만 새 단건 분석은 원문 버전 facts를 직접 사용한다. 숫자 참조 검사는 의미·번역 정확성의 증명이 아니다.
- 사용자가 요청한 최종 순서: 로컬 전체 검증 뒤 commit/push → PR/CI. 테스트를 생략한 운영 우회나 서버 소스 빌드는 하지 않는다. 실행·지원 범위는 docs/briefing/structured-insight-runbook.md에 기록했다.
- Learner's High 대조: DB/Storage p.6의 상태·조건부 변경과 API 계약/검증 p.12 질문을 V5, StructuredInsightService.approve, StructuredInsightFlowTest/HttpTest에 적용했다. AI p.13은 모델 형식과 수치 참조 거부 시험에 한정한다. 실제 모델 품질·에이전트·확장성 실증을 주장하지 않는다.

2026-12-03 최종 집중 검증: Windows Java 21 신규 시험 10개와 실행 JAR 성공. 실행 로그 work/tools/structured-insight-focused.log. WSL 실행은 도구에서 E_ACCESSDENIED, 로컬 Redis/OpenSearch 포트는 미노출로 사용자에게 기존 Ubuntu verify.sh 실행을 요청했다. 전체 로컬 검증 전에는 push/CI 완료로 쓰지 않는다.

2026-12-03 Ubuntu 전체 검증 중간 결과: Java 127개, 실제 OpenSearch 3개 모두 실패/오류/생략 0, JAR 성공. build/local-validation.log의 BUILD SUCCESSFUL in 2m 56s 확인. 현재 Docker 이미지 빌드 중이며 최종 LOCAL_VALIDATION_PASSED 이후 push한다.

2026-12-03 로컬 최종 결과: build/local-validation.log의 LOCAL_VALIDATION_PASSED 확인. Java 127개·실제 OpenSearch 3개 모두 실패/오류/생략 0, 실행 JAR·Docker 이미지 성공. 이미지 manifest list sha256:9053a7e95f907439669d4b88c3e8128f9afa39e2d90e60ea1bd708f03f2c088c. 신규 집중 시험은 10개다. 실제 Gemini 공급자 호출·내용 승인·운영 배포는 이 결과에 포함되지 않는다.

## 2026-12-04 인사이트 검증 실패 후 한 번의 수정 요청

- 실제 SSM 결과를 조회해 숫자 또는 번역 검증 거부로 저장되지 않은 상태를 확인했다. StructuredInsightService에서 거부된 결과를 저장하지 않고 정해진 오류 이유를 모델 지침에 추가해 한 번만 재작성한다. 원문과 facts는 동일하며 검증 조건을 완화하지 않는다.
- 숫자·번역 실패 메시지를 분리하고 절 제목에도 숫자 검사를 적용했다. 두 번째도 실패하거나 provider가 실패하면 중단한다. 잘못된 응답 원문을 로그나 프롬프트에 재사용하지 않는다.
- 로컬 Java 21 집중 시험 12개와 JAR 통과. 정상 수정 후 한 건 저장/계속 실패 시 두 호출·저장 0/공급자 오류 시 한 호출을 검증했다. 전체 Ubuntu 검증은 도구 WSL E_ACCESSDENIED로 사용자 실행을 요청했다. 결과 확인 전 push하지 않는다.
- Learner's High 대조: p.13의 형식/품질 질문에 적용한 제한 재작성, p.6 저장 경계, p.12 공급자 실패와 검증 실패 분리. 코드 StructuredInsightService.generateValidated, StructuredInsightFlowTest. 실제 Gemini 품질·자동 승인·확장성은 미검증이다.

## 2026-12-04 숫자 전면 금지 철회와 본문 수치 복원

- 문제·선택: 숫자를 표로만 분리하고 본문·제목에서 거부하면 상승률과 매출 규모가 설명에서 사라진다. 숫자 전면 금지를 철회하고 실제 표시할 수치와 계산 근거를 서버가 제공하도록 바꿨다. 위의 재시도 수정안에서 숫자 금지를 유지한 판단은 이 변경으로 대체한다.
- 변경 파일·구조: InsightNumberRenderer를 추가했다. StructuredInsightService의 입력 카탈로그·본문 참조 치환·매출액 누락 검사와 연결하고 FinancialFact.display도 한글 금액으로 제공한다. 저장·공개 API의 text는 이미 숫자가 포함된 완성 문장이다. 숫자가 든 문장을 클라이언트가 별도 조립할 필요가 없다.
- 추가 기능: 원문 값/기간 표시, 전년 동기 증감률(BigDecimal, 소수 한 자리 HALF_UP), 이익률 차이(%p). 동일 지표·단위·기간·회계 기준·사업부만 비교하며 이전 값이 0/음수인 성장률은 만들지 않는다. 모델은 카탈로그 참조 또는 정확한 표시 문자열을 사용할 수 있다. 참조 누락·새 수치·기간/단위/부호 변경을 거부하고 수치 없이 fact ID만 붙인 핵심 실적도 거부한다.
- 사용자 요청·한계: 기존 승인본을 바꾸지 않는다. '상승률'은 현재 추출된 공시 실적의 증감률이다. 외부 주가 수익률·경영진 수치 전망·EPS·미지원 KPI 추출이 추가된 것은 아니다. 문장 의미·증가/감소 방향·수량을 한글로 풀어 쓴 표현은 사람 검토가 필요하다. 카탈로그는 생성의 비공개 provenance에 저장해 계산 입력·수식을 확인할 수 있다.
- 시험: 새 수치/비교 단위 시험과 생성→승인→공개 본문 시험을 추가했다. 현재 변경의 집중 시험·전체 로컬·CI 결과는 확인 후 기록한다. 앞선 Ubuntu Java129/OpenSearch3/JAR/Docker 통과는 이 숫자 변경 전 코드의 결과다.
- Learner's High 대조: AI p.13의 형식 통과와 실제 정보 품질 차이를 숫자 소실 문제에 적용했다. p.6은 최종 수치 본문·계산 카탈로그의 스냅샷 저장, p.12는 승인 공개까지 문자열 유지 시험으로 연결했다. 실제 Gemini 내용 품질과 수치 지표별 의미 정확성은 아직 검증하지 않았다.

## 2026-12-04 계획 대조와 CAMT·SPCX 누락 복원

- 기준·작업량: [사용자 공개 계획](docs/camt-spcx-release-plan.md)의 §4~8을 [G01~G12 대조표](docs/reviews/structured-insight-plan-gap-review.md)로 분해했다. 기존 숫자 전면 금지·전망/EPS/사업부 제외·전체 원문 전달·공통 근거만 제공한 상태는 계획 미달로 정정한다. 후속 에이전트/Alpaca 범위와 실제 두 콘텐츠 공개 기준을 삭제하지 않는다.
- 파일·구조: insight 패키지에 기업별 수치 adapter·표 grid·수치 표시/비교·발행 coverage 검사·snapshot registry·영속 run/lease·검색 평가를 추가했다. StructuredInsightService/Operator는 이를 조합한다. ingestion은 SEC 같은 accession 첨부 선택과 헤더/절 문맥 보존, 10,000청크 예산을 사용한다. V6는 생성·검색 작업 상태와 철회 컬럼, V7은 기존 원문을 보존하는 파싱 버전 유일 키다. 기존 v1과 공개 GET의 승인 경계를 유지한다.
- 선택 이유·추가 기능: 금융 값은 모델 산술이나 문자열 존재 여부만으로 확정하지 않는다. 기간/통화/배율/GAAP/사업부·실적/전망·분모를 보존하고 Java 계산과 본문 참조 치환을 사용한다. 설명·전망·위험은 등록된 불변 세대에서 문서 필터를 적용해 세 주제로 검색하고 DB 원문을 재검증한다. 숫자 설명 누락을 공개 coverage에서 차단한다. 모델 유효성 실패만 한 번 재작성하며 성공 입력은 재사용한다.
- 오류·수정: 표 자체를 자식 표로 판단한 버그, 사업부 열 헤더를 매출 행으로 읽은 충돌, shared fixture 변조 전파, 코드에 추가된 SPCX 기본 설정에 대한 기존 단일 발행인 시험 기대를 수정했다. SEC 대조에서 분기 자본지출과 누적 현금 취득 지출이 다른 지표임을 확인해 분리했다. 상세는 대조표에 남겼다.
- 검증: Java 21 집중 78개와 JAR 통과. 고정 40사례는 수치16/내용 경계8/근거8/실패8, 분할 tuning24/holdout16이다. 이는 개발 회귀이며 독립적인 실제 모델 품질 홀드아웃 성과가 아니다. 새 실제 OpenSearch registry/세 모드 연결 시험을 추가했고 Ubuntu 전체 시험·Docker 확인을 요청했다. 해당 결과 전 Java push를 하지 않는다. 웹은 계약 확장과 수치·원문/저장 상태 UI를 별도 브랜치에서 검증한다.
- 미검증·외부 조건: 로컬 SEC 다운로드가 차단되어 원본 HTML 전체 파싱·실제 Gemini 의미/번역 품질·두 콘텐츠 승인/공개·운영 지연/비용/작은 부하는 아직 미완료다. 구현/단위·실제 엔진/CI·실모델·공개 인수를 구분한다. 운영 소스 수정/빌드나 즉석 실행기로 검증을 대체하지 않는다.
- Learner's High 대조: p.6은 원문/파싱·생성 입력 해시와 idempotency·lease·상태 조건부 갱신, p.12는 실제 엔진+HTTP/보안/고정 조회·철회, p.13은 재무 입력과 설명의 역할 분리·재작성 상한·누락 게이트에 적용했다. 코드와 고정 시험의 구현 근거이며 원본이 이 금융 설계를 제시했거나 토스증권 내부 기술을 복제했다는 의미는 아니다.

로컬 최종 근거: 2026-12-04 11:45 KST의 build/local-validation.log에서 Java188·OpenSearch4, 실패/오류/생략0, JAR·Docker 및 LOCAL_VALIDATION_PASSED 확인. 실제 엔진의 추가 시험은 두 기업의 registry·고정 세대·문서 필터·BM25/vector/hybrid 평가 연결을 합성 벡터로 확인한다. 로컬 Docker manifest list sha256:db9d60062c80f819fd9fc5cc3dfba9f2105964131192884c1aa1d8d222acb472. 웹 최종 head15141667의 PR21 CI/미리보기 성공도 별도로 확인했다. Java 원격 CI와 실제 원문/모델·공개 인수는 이 로컬 결과와 구분한다.

## 2026-12-04 두 기업 초안 반복 절차

변경 구조·선택 이유·검증·미검증 범위는 [자동 갱신 지침](docs/briefing/automatic-insight-refresh.md)에 기록했다. Java InsightRefreshRunner가 기존 수집/정량 추출/검색/생성 서비스를 조합하고 승인 함수는 호출하지 않는다. 새 고정 SSM/OIDC 환경과 digest 실행으로 서버 빌드를 피하고 CI 출력은 식별자·해시·finding 수로 제한한다.

Learner's High 대조: DB 정합성 p.6과 AI 비용/품질 p.13의 질문을 문서별 snapshot 재사용·입력별 초안 중복 제어·실패 격리·공개 전 검토에 적용했다. 새 브로커/분산 트랜잭션이나 독립 모델 품질 검증을 구현했다고 주장하지 않는다. Java 집중 시험과 JAR은 통과했으며 전체 로컬/실제 OpenSearch·인프라 시험/CI·새 AWS 실행은 아직 미검증이다.

2026-12-04 17:12 KST 로컬 최종: Java193/OpenSearch4 모두 실패·오류·생략0, 자동화 인프라5개, JAR·Docker 및 LOCAL_VALIDATION_PASSED 확인. 로컬 manifest list sha256:21db741ae533ca90fc1b5a482d4e05c80d34e7c668260b94defff49d944ea52d. 원격 CI·새 자동화 SSM/OIDC 설치/예약 실행은 아직 미검증이다.
# 기업별 자동 갱신 실패 격리 — 2026-12-05

- PR #54 후속: `InsightRefreshRunner`의 기업별 오류 경계 안으로 수집과 청크 준비를 이동하고, `KeywordReadinessService`에 종목별 트랜잭션 진입점을 추가했다. 수집 실패/손상 청크로 다른 기업까지 중단되는 문제를 대상으로 한다. 취소는 즉시 전파하고 자동 승인·공개는 추가하지 않는다.
- 신규 회귀 4개와 기존 롤백 시험 보완, 구조·선택 이유·부분 저장 집계 한계는 [기능 리뷰](docs/reviews/issuer-refresh-isolation-review.md)에 기록했다. 사용자 요청에서 doChallenge만 후속 수정하며 웹·Python 연구는 확대하지 않았다.
- 검증: 초기 에이전트 실행은 Gradle 다운로드/권한 정책으로 막혔으나 사용자 PowerShell 실행 후 2026-12-05 13:00:07 KST XML에서 runner8/retrieval6, 합계14개 실패·오류·생략0을 확인했다. `git diff --check` 통과. 전체 Java·이번 변경의 JAR·Redis/OpenSearch·Docker·CI는 미검증이며 Linux 엔진도 미연결이다. 로컬 전체 검증 전 commit/push·운영 배포하지 않았다.
- Learner's High 대조: p.12 장애 시험, p.6 준비 상태의 트랜잭션 경계를 집중14개 통과에 연결했다. 실제 운영 복구·실모델 품질은 미검증이다.

## 비실적 공시 선택과 자동 갱신 리뷰 반영 — 2026-12-05

- PR #54의 비실적 공시 탐색 중단과 기업별 수집 실패 격리를 수정했다. `FinancialFactExtractor`의 별도 비재무 상태, `StructuredInsightService.hasQuarterlyResults`의 원문/청크 검증과 제한된 예외 처리, runner의 기업별 수집/준비 경계가 핵심이다. 신규 선택 시험8개와 앞선 격리 회귀4개를 포함한다.
- [기능 리뷰](docs/reviews/pr54-review-fixes-review.md)에 구조·선택 이유·추가 기능·시험 자료 오류와 실제 결함 재현·사용자 점검·남은 한계를 기록했다. 원본 수치와 인용 검증·사람 승인 정책을 낮추지 않았고 웹·Python 연구는 수정하지 않았다.
- Docker Desktop Linux 엔진에 연결하고 격리 Redis/OpenSearch 정상 상태를 확인했다. 집중28개/JAR, 전체 Java205개/실제 OpenSearch4개(실패·오류·생략0), 자동화 계약5개와 로컬 Docker 이미지 빌드가 통과했다. 이미지 ID·실행 로그는 상세 리뷰에 기록했다. 원격 게이트는 push 이후 별도 확인한다. 실제 SEC/Gemini·내용 승인/공개·AWS 자동화 활성화는 이번 검증이 아니다.
- Learner's High 대조: p.6 원문/청크 정합성, p.12 실제 결함 재현과 동일 회귀 통과, p.13 비재무 자료의 생성 거부를 코드/시험에 연결했다. 실제 모델 품질이나 운영 복구 성공으로 확장하지 않는다.

## 실제 공시 오류 수정 통합 — 2026-12-07

PR #54 원격 7905568의 비실적 판별·무결성·기업별 실패 격리를 보존하고, 미커밋 상태였던 수치 토큰 참조·SPCX 사업부/주석 단위·가정적 실적 제외·현금유출 구분 수정을 통합했다. [파일·설계·오류·시험·남은 인수 기록](docs/reviews/pr54-real-source-integration-review.md)을 따른다. 집중98개(실패·오류·생략0)/JAR·인프라5개 및 실제 CAMT30/SPCX66 facts 추출과 주요 원문 값11/14개 대조가 통과했다. 전체 Redis/OpenSearch·Docker·새 CI·실제 Gemini 내용/공개·자동화는 이번 결과로 대체하지 않는다.

Learner's High 대조: p.6 해시/정책 버전, p.12 실패 회귀 재실행·실제 원문 감사, p.13 수치 토큰과 검증 근거 연결에 적용했다. 모델 의미 품질과 운영 인수는 별도다.

2026-12-07 09:26 KST 로컬 최종: Ubuntu Docker 연결 후 이 통합 트리의 verify.sh를 직접 실행했다. Java213·실제 OpenSearch4 모두 실패·오류·생략0, 인프라5개, JAR·Docker 및 LOCAL_VALIDATION_PASSED를 확인했다. 로그 build/local-validation.log, 로컬 이미지 manifest list sha256:f523daea72877794d3072eb44885e68a4d6116c17b21091e905d4a217863c9ca. 초기 WSL 접근 제한은 승인된 실행으로 해소했다. 새 원격 CI·운영 콘텐츠/배포/자동화 인수는 별도다.

## 자동 갱신 SSM 변수 해석 오류 — 2026-12-07

실제 설치에서 Docker Go template가 SSM 변수로 해석돼 실패했다. 고정 helper를 동일 바이트의 base64 payload로 전달하도록 renderer를 보완하고 원본 동일성·이중 중괄호 부재·구문 회귀를 추가했다. 로컬 계약6개 통과이며 Java/Docker 입력은 PR54 전체213/OpenSearch4 검증과 같다. 권한·실행 로직은 바꾸지 않는다. [오류·구조·검증·남은 조건](docs/reviews/insight-refresh-ssm-render-review.md).

Learner's High 대조: p.12의 모의 검사와 실제 서비스 검증을 구분해 재현을 회귀로 추가했다. 실제 자동 실행은 별도 인수다.

## 실제 초안의 위험 근거·필수 설명 보완 — 2026-12-07

실제 CAMT REVIEW의 중요 설명 누락2건·위험 본문 검색 누락과 SPCX claim 검증 거부를 확인했다. 세 주제 하이브리드 검색에서 내용 없는 위험 제목을 제외하고, 공개 검사와 같은 필수 사실 목록·한 번의 coverage 재작성·고정 거부 이유를 추가했다. 모델 최대2회·수치/기간/근거/승인 경계는 유지한다. [파일·오류·설계·시험·미검증 범위](docs/reviews/insight-generation-completeness-review.md). 집중95개/JAR 통과, 전체 로컬/새 실제 모델·공개·자동화 인수는 별도다.

Learner's High 대조: p.12 실제 실패의 회귀와 재실행, p.13 근거·내용 충분성과 제한된 재작성, p.6 입력 중복 방지·무결성 보존에 연결했다. 실제 검색 품질 성과는 합성 벡터 시험으로 주장하지 않는다.

2026-12-07 09:54 KST 로컬 최종: Java216/실제 OpenSearch4 모두 실패·오류·생략0, 인프라6개·JAR·Docker·LOCAL_VALIDATION_PASSED. 보존 로그 work/tools/insight-completeness-local-validation-20261207.log. 로컬 manifest list sha256:8bf49f0966483da218102e31db5bb7f8425801e054d9f5266c11c57cb6aeb9f8. 실제 고정 CAMT 색인의 진단용 BM25 질의에서도 위험 본문234/235가1/2위, 제목210은4위였다. 이 단일 질의의 BM25 결과를 전체 하이브리드/Gemini 품질 개선 성과로 표현하지 않는다. 새 실제 생성과 내용·공개·자동화 인수는 별도다.

## 실제 자동 갱신의 목적 판별·벡터 재사용·표현 보완 — 2026-12-07

CAMT finding0 초안 생성과 SPCX 사건성8-K 선택 실패를 실제 실행에서 확인했다. 제한된 사건 목적 판별·발행인/무결성 차단, 검증된 동일 텍스트 벡터의 재사용과 새 원문 출처 보존, 수치/전망 조건 검증 후 제한된 한국어 표현 정리를 추가했다. [파일·근거·설계·오류 정정·시험·남은 인수](docs/reviews/current-report-and-embedding-reuse-review.md). 표현 수정 전 전체234/OpenSearch4·인프라6·JAR·Docker 통과, 최종 결과는 별도 기록한다.

Learner's High 대조: p.6 원문 버전과 계산 재사용 정합성, p.12 실제 실패/변조/재사용 회귀, p.13 수치·전망 조건과 사람 검토 경계를 적용했다. 실제 비용/시간 개선과 콘텐츠 공개는 검증 전 완료로 표현하지 않는다.

2026-12-07 14:10 KST 최종 로컬: Java237/실제 OpenSearch4 모두 실패·오류·생략0, 인프라6개·JAR·Docker·LOCAL_VALIDATION_PASSED. 보존 로그 work/tools/event-selection-vector-cache-final-validation-20261207.log. 로컬 manifest list sha256:5eea22a35e5de4c74bb0c68d9bdde221b5c2dc5162a9b5c428269b20ade39aab. 실제 엔진의 합성 벡터 자료에서 재사용14/신규0→재사용14/신규1, 재사용36/신규0→재사용36/신규1을 확인했다. 새 출처 ID/해시 반환도 확인했으며 실제 Gemini 비용/시간 결과와 구분한다. 원격 CI·새 운영 실행·정확한 콘텐츠 승인/공개·프론트 인수는 후속 기록한다.

## 2026-12-07 실제 생성의 숫자 표현·실패 진단

[기능 리뷰](docs/reviews/insight-numeric-generation-diagnostics-review.md): StructuredInsightService 생성 지시/정책 v7, InsightFailureDiagnostics, RefreshRunner 비공개 고정 코드와 시험을 변경했다. 실제 SPCX VALIDATION 실패를 확인하고 서버 수치 렌더링·검증을 유지하며 모델 입력 형식을 명확히 한다. 공개 CI 계약·자동 승인/임의 실행 권한은 추가하지 않는다. 로컬·CI·실자료 결과는 별도 기록한다.

Learner's High 대조: p.9~10 관측 필드·p.12 실패 재현·p.13 수치 표시 경계. 검증하지 않은 모델 성공률·운영 부하 성과는 주장하지 않는다.

## 2026-12-07 공시 유형 숫자 경계

[리뷰](docs/reviews/source-form-number-context-review.md): InsightNumberRenderer/StructuredInsightService의 검증된 Source.form 카탈로그와 UnverifiedInsightNumberException 제한 진단을 추가했다. `10-Q` 같은 원문 유형 식별자까지 재무 숫자로 거부되는 별도 재현 오류를 보완한다. 실제 SPCX NUMBER_GROUNDING의 정확한 문자열은 아직 미확인이다. 금융 수치·기간 검증·기존 자동화/승인 권한은 유지한다. 생성·공개 회귀와 로컬/CI/실제 모델 결과는 구분한다.

Learner's High 대조: p.9~10 제한 관측, p.12 경계 재현·부정 시험, p.13 올바른 식별자/수치 표시. 근거 경로는 위 리뷰다.

## 2026-12-07 분기·누적 실적 전체 설명

[리뷰](docs/reviews/quarter-ytd-insight-coverage-review.md): StructuredInsightService의 requiredCoverage/하이라이트8개/CapEx-현금 구분, SPCX 세 주제 질의, 표시 반복어 정리와 회귀를 추가했다. 실제 자동 생성의 누적 지표7개 누락이 수정 근거다. 계획의 핵심 숫자와 기간을 줄이지 않는다. 모델 최대2회·승인·공개·원문 무결성 경계는 유지한다. 로컬/CI/실제 재생성 결과는 별도로 기록한다.

Learner's High 대조: p.12 실제 누락 재현·회귀, p.13 수치/기간·현금 지표 구분, p.9~10 작업 성공과 품질의 분리. 구현 파일·시험과 미완료는 위 리뷰에 명시한다.

## 2026-12-08 Alpaca 뉴스 수집·거래일/수치 계산

변경 파일·설계 이유·추가 기능·계획과의 관계·시험/미검증·Learner's High 대조는 [기능 리뷰](docs/reviews/alpaca-news-capture-review.md)에 기록한다. [원본 명세](docs/references/shockgraph-us-fintech-priority-spec-2026-12-03.md) §3.1/4/7과 [금요일 실행 카드](docs/news-market-release-2026-12-11.md)를 연결했다. Alpaca 공급원은 기존 결정이다. 이번 수집 단계를 뉴스 요약/공개 API/웹/자동화 전체 완료로 표시하지 않는다.

## 2026-12-08 뉴스 요약·등락 근거 공개 연결

[기능 리뷰](docs/reviews/daily-news-publication-review.md)에 V8 원본/시세/뉴스 저장, 검증 숫자 렌더링, 뉴스 하이브리드 검색, 다섯 섹션 생성·해시 승인·공개 GET, 고정 ECR 자동화를 기록했다. 오늘 받은 증분 수집 명세는 [후속 계획](docs/daily/news-ingestion-follow-up-plan.md)으로 대조했고, checkpoint/영속 index job/실제 MySQL 동시성은 미구현으로 남겼다. 로컬·CI·실자료·공개를 각각 판정한다.

Learner's High 대조: p.6 원본/관측·정합성, p.9~10 고정 실패 진단, p.12 실제 검색/CORS/변조/회귀, p.13 수치·출처·사람 검토. 코드와 시험·남은 조건은 위 리뷰에서 확인한다.

## 2026-12-09 로컬 개발 재개·수집 안정성

사용자 결정으로 GitHub 접근과 무관하게 로컬 개발·시험·커밋을 계속한다. 기존 세 저장소 Git 이력 bundle를 보존했고 원격 쓰기/Actions/배포는 하지 않는다. [기능 리뷰](docs/reviews/local-news-ingestion-reliability-review.md): Alpaca HTTP header+body 전체 제한·바이트/Content-Type·취소, 실제 MySQL8.4 입력/승인/rollback/동시 import 시험, 중복 키·잠금 경쟁의 제한된 새 트랜잭션 재시도를 구현했다. 실제 MySQL 최초 실패를 수정한 집중3개는 통과했고 전체 로컬 결과는 리뷰에 별도 기록한다.

Learner's High 대조: p.6 실제 MySQL rollback/정합성, p.9~10 고정 오류·본문 시간/크기 예산, p.12 느린 body/인터럽트/동시4개 import, p.13 외부 모델 비용과 DB 재시도 분리. checkpoint/영속 색인 job·운영 결과는 아직 적용 성과가 아니다.

2026-12-09 최종: Java298/MySQL3/OpenSearch5/인프라11, Redis/JAR/Docker/LOCAL_VALIDATION_PASSED. 신규 원격 CI·실자료·배포 미실행. 상세는 위 로컬 수집 안정성 리뷰.

## 2026-12-09 뉴스 증분 수집·영속 비동기 색인

[구현 리뷰](docs/reviews/incremental-news-indexing-review.md)와 [실행·복구 지침](docs/daily/incremental-news-runbook.md): V9에 provider/scope lease·checkpoint/revision/fence·불변 원본 page·기사 버전/종목·영속 index job·벡터 cache/문서 embedding 예산을 추가했다. HTTP→짧은 page+job TX→상한 CAS, 별도 claim→외부 embedding/index→검증 완료를 구현하고 원문/시점/권한을 재검증하는 내부 BM25/vector/RRF 조회를 연결했다. 기존 SEC/V8 공개 계약·자동 승인·GitHub/Actions/AWS 배포는 변경하지 않는다.

Learner's High 대조: p.6 기사+job 원자성·checkpoint/CAS·최초 관측, p.9~10 queue/checkpoint 지연·고정 오류·문서 embedding 예약 수, p.12 실제 MySQL/OpenSearch 경쟁/lease 회수/부분 실패/재사용/시점·원본 검사, p.13 모델 예산과 근거/기존 승인 경계. 실제 품질·비용·운영 성공은 로컬 합성 시험으로 주장하지 않는다. 집중 검증과 전체/WSL prod 프로필 결과는 위 리뷰에 구분해 남긴다.

2026-12-09 최종: Java304/MySQL13/OpenSearch5/뉴스통합3/인프라11/JAR/Docker 통과, WSL_NEWS_PRODUCTION_PROFILE_PASSED. 실제 외부 제공자·AWS·원격 CI·공개는 별도 미실행. 실행·복구 지침과 로컬 한계는 위 리뷰를 따른다.
