# Learner's High 개발 대조 기록

2026-12-11 최종 실자료 대조(p.6/12/13): immutable capture/검색/검토 의견 해시와 재사용을 실제 Gemini 초안에 적용했다. 원문 숫자23개 참조·인용14개를 raw 일봉/뉴스와 독립 검사했고, 제공본문과 publisher 원문의 시각·범위 차이를 확인해 CFO 기사를 검토 이력이 있는 이전 배경으로 제한했다. v8 전체 Java315와 실제 MySQL/OpenSearch·WSL prod 프로필은 통과했다. CAMT feed0와 외부 기사 존재 차이, Barchart 전문 미확인, 원발행 시각 자동 정규화·공개 미완료를 기록했다. 이는 주가 인과·검색 성능/사업 성과의 실증이 아니다. [실자료 리뷰](../reviews/actual-news-local-acceptance-review.md).

2026-12-11 실자료 인수 보충(p.6/12/13): 실제 기사13개 저장 뒤 Spring proxy public 필드 참조로 mapper가 null인 색인 실패를 재현했다. private 의존성/getter·실제 proxy 회귀와 prod 주입 bean 인수를 추가했다. raw 시세의 독립 Decimal 검산과 원문 숫자/문장 귀속 대조는 [실자료 리뷰](../reviews/actual-news-local-acceptance-review.md)에 별도로 기록한다. 실제 종목 등락의 인과 확정을 뜻하지 않는다.

## 2026-12-11 — 증분 검색을 고정 요약 근거로 연결

p.6/p.12/p.13 질문을 검색 결과 변경과 생성 재사용 문제에 적용했다. IncrementalDailyEvidenceSource/V10에 버전·문단·job/fence·검색 계약을 고정해 생성 hash에 포함했다. 실제 MySQL/OpenSearch 집중 시험에서 준비 대기·수치·승인/공개·정정/변조를 확인했다. 하락·설명 누락·PARTIAL·생성 중 제한을 최종 회귀에 포함한다. [리뷰](../reviews/incremental-daily-briefing-review.md)의 최종 결과와 실제 제공자 인수는 구분한다. 실제 인과·예측 성능은 주장하지 않는다.

## 2026-11-20 — CAMT 화면 연결을 위한 Java 목록 계약

- **원본 p. 6:** 데이터 정합성·중복 처리 질문을 화면 진입 여부와 실제 승인 상태를 분리하는 데 적용했다. 원본에 이 프론트 계약이 있는 것은 아니다.
- **우리 문제:** 승인 GET 코드가 있어도 공개 종목 목록의 CAMT `briefing=false` 때문에 웹에서 패널을 볼 수 없었다.
- **선택·검증:** [InstrumentCatalog](../../src/main/java/com/fitmeet/instruments/InstrumentCatalog.java)는 Java 공개 모드일 때 CAMT만 지원으로 표시한다. [HTTP 시험](../../src/test/java/com/fitmeet/briefing/JavaBriefingHttpIntegrationTest.java)은 미승인 상태와 승인 SEC 인용을 확인한다. [한 종목 흐름 시험](../../src/test/java/com/fitmeet/briefing/CamtBriefingFlowIntegrationTest.java)은 합성 원문부터 승인 공개 GET까지의 상태 순서를 확인한다. 실제 원문·모델 생성·사람 검토·외부 브라우저는 미검증이다.


## 2026-11-20 — 비웹 운영자 초안·검토 경로

- **원본 p. 6:** 저장 정합성과 중복 처리에 관한 질문을 검토 시점의 원문 검증과 연결했다. 원본이 사람 검토 도구나 CLI 구조를 제시한 것은 아니다.
- **우리 문제:** DB에는 해시 조건부 승인 메서드가 있어도 실제 운영자는 초안 생성·인용 근거 열람 경로가 없었다.
- **선택·코드:** [운영자 명령](../../src/main/java/com/fitmeet/briefing/operator/BriefingOperatorRunner.java)은 비웹·명시적 액션만 받고, 인용 청크 텍스트·메타데이터를 다시 확인한 뒤 기존 승인 서비스를 호출한다. [시험](../../src/test/java/com/fitmeet/briefing/operator/BriefingOperatorRunnerTest.java)은 승인 전/후 공개 상태와 손상 거절을 확인한다.
- **검증 상태:** 로컬 Gradle 다운로드가 차단돼 원격 Java 회귀 결과를 별도로 확인한다. 서버 접근자 신원과 입력된 검토자 ID의 일치, 사람의 의미 판단, 실제 SEC/Gemini 호출은 검증하지 않았다.

## 2026-11-20 — CAMT 운영 공급자 설정

- **원본 p. 6:** 저장 상태의 정합성 질문을 운영 HTTP 상태와 공개 데이터 상태의 구분에 적용했다. 원본이 이 환경변수나 배포 구성을 제안한 것은 아니다.
- **우리 문제·선택:** CAMT GET은 HTTP 200이지만 기본 Python 공급자에서 `pending`을 반환할 수 있다. [Compose](../../deploy/compose.yaml)와 [Blue/Green 구성](../../deploy/compose.bluegreen.yaml)이 `BRIEFING_PUBLIC_PROVIDER`를 API 컨테이너에 넘기게 하고 기본은 `python`으로 유지했다.
- **검증 범위:** Compose 설정과 CI를 확인할 예정이다. 운영에서 `java` 선택, 실제 자료·검토·승인, 외부 웹 화면의 `ready`는 별도 실증 대상이다.


이 문서는 사용자 제공 *Learner's High 서버 3기 세션자료*의 질문을 개발 판단에 어떻게 사용했는지만 기록한다. 페이지별 현재 구현은 [구현 대조표](learners-high-implementation-map.md)에 있고, 이력서·포트폴리오에 쓸 표현은 [별도 근거 문서](../portfolio/java-rag-briefing-evidence.md)에 둔다. 토스의 구현을 동일하게 재현했다는 주장은 하지 않는다.

## 2026-11-19 — 브리핑 모델 공급자 추가

- **원본 p. 13:** “더 싼 모델로 바꿀 수 있을까? 결과 퀄리티는 계속 유지될까?”는 비용과 결과를 함께 비교하라는 질문이다. 원본이 특정 Gemini 모델이나 RAG 알고리즘을 제안하지는 않았다.
- **우리 문제:** OpenAI만 연결된 상태에서 실제 공시 요약 품질/비용을 확인하기 전에 공급자를 확정하기 어려웠다.
- **선택·코드:** [Spring AI 공통 모델 경계](../../src/main/java/com/fitmeet/briefing/generation/SpringAiBriefingModel.java)는 유지하고 [의존성](../../build.gradle)과 [설정](../../src/main/resources/application.yml)에 Google GenAI를 추가했다. `none` 기본값과 JSON/인용 검사는 유지하고 공급자만 `google-genai`로 선택할 수 있게 했다. [공급자 컨텍스트 시험](../../src/test/java/com/fitmeet/briefing/generation/GeminiProviderContextTest.java)은 가짜 키로 자동 설정을 확인하며 외부 호출은 하지 않는다.
- **검증 상태:** PR #33 코드 커밋 `8b542f2`의 Java 전체 시험/JAR·후보 이미지·Compose·Blue/Green 등 일곱 원격 워크플로가 성공했다. 가짜 키 컨텍스트 시험의 모델 선택까지 확인한 것이며 실제 Gemini 호출·품질/비용 비교는 API 키와 동일한 평가 집합이 없어 아직 하지 않았다. 합성 시험을 “무료 Gemini 품질 검증”이라고 부르지 않는다.
- **다음 비교:** 고정한 공개 SEC 원문 30건을 같은 시점·질의로 재생해 유효 JSON/인용, 근거 일치, 한글 가독성, 지연, 토큰 비용을 모델별로 기록한다. 실패·자료 부족도 함께 남기고 유료 호출과 운영 채택은 별도 판단한다.

## 2026-11-19 — Java 승인 결과 공개 응답

- **원본 p. 6·13:** 데이터 정합성과 AI 결과 품질의 질문을 공개 조회에 적용한다.
- **문제:** DB의 승인 초안은 단일 문자열 요약과 숫자 청크 ID인 반면, 웹은 근거별 문자열 ID와 HTTPS 출처를 요구한다.
- **선택:** [공개 변환기](../../src/main/java/com/fitmeet/briefing/JavaBriefingPublication.java)가 저장된 승인 버전을 기존 [GET](../../src/main/java/com/fitmeet/briefing/BriefingController.java)의 계약으로 변환한다. [시험](../../src/test/java/com/fitmeet/briefing/JavaBriefingPublicationTest.java)은 승인 결과와 비공개·잘못된 링크를 다룬다.
- **판정:** 코드와 시험을 PR로 검증한다. 실제 공시·모델·운영 조회의 종단 검증과 부하 수치는 기록되지 않았다.
## 2026-11-24 — 접수 시각과 새 수집 시각을 분리한 CAMT 기간 조회

- **원본 DB/Storage p. 6:** 정합성 질문을 근거 검색과 초안 저장 전 재검증의 기간 일치에 적용했다. 수집 시각이 오늘이어도 SEC 접수 시각이 20일 전이면 기본 7일 조회에 넣지 않는다.
- **코드·시험:** [생성](../../src/main/java/com/fitmeet/briefing/generation/BriefingGenerationService.java), [초안 재검증](../../src/main/java/com/fitmeet/briefing/publication/BriefingDraftService.java), [공개 기간 판정](../../src/main/java/com/fitmeet/briefing/JavaBriefingPublication.java), [합성 흐름 시험](../../src/test/java/com/fitmeet/briefing/CamtBriefingFlowIntegrationTest.java). Java 모드 `30d`를 명시한 경우에만 오래된 승인 공시를 `stale`로 반환한다.
- **상태:** 코드와 시험 작성. 실제 EC2의 SEC 수집·모델 호출·승인·공개 GET은 미검증이며 원본이 이 금융 데이터 기간 규칙을 제안한 것은 아니다.

## 2026-11-24 — 운영 CAMT 수집의 중복·결과 확인

- **원본 DB/Storage p. 6:** 중복과 정합성 질문을 반복 수집에 적용했다. [고정 SSM 작업](../../deploy/camt_ingest/run.py)은 Java의 기존 원문 해시·중복 차단과 청크 준비 검사를 호출하고, 준비된 문서의 SEC URL·접수/수집 시각·짧은 본문만 반환한다.
- **검증 상태:** [모의 시험](../../deploy/test_camt_ingest.py)은 명령·역할·응답 범위를 확인했다. 실제 AWS/SEC/운영 MySQL 수집은 아직 아니다. 이 자동화가 토스 원본의 코드라는 뜻이 아니다.

### 2026-11-26 이미지 빌드와 실행 분리

테스트·마이그레이션 p.12의 검증/전환 질문에 대해 `deploy/image_release.py`와 `deploy/test_image_release.py`로 검증한 이미지의 digest 승격 및 이전 이미지 복구를 구성했다. 모의 시험이며 실제 ECR/EC2 실행은 미검증이다. ECR·Buildx 선택은 우리 인프라에 따른 설계이고 원본의 구현 방식이라고 주장하지 않는다.
# 2026-11-30 이미지 게시와 SSM 운영 배포

p.12의 전환 검증 질문을 게시/운영 권한 분리, digest/커밋 입력 검증, 고정 SSM 문서/해시, 기존 API 복귀 경계에 연결했다. deploy/production_release.py와 test_production_release.py, image-publish.yml/production-deploy.yml을 함께 읽는다. 신규 계약 6개 성공이며 Linux CI와 실제 AWS/DB/공개 인수는 별도다. ECR/OIDC가 원본 기술이라고 주장하지 않는다.


## 2026-12-01 Java 전용 공개 경로

Python 내부 HTTP 게이트웨이와 provider 선택을 제거하고 Java 승인 DB 조회로 통일했다. p.6의 정합성과 p.12의 연결 검증을 저장/해시 승인/공개 HTTP 응답 및 웹 파서 계약에 대조했다. 운영 MySQL에는 문서/청크/초안이 0건이고 모델/SEC 설정도 없음을 확인했다. 코드 시험과 실제 모델·사람 검토 공개는 별도이며, 후자를 완료로 주장하지 않는다. [구조와 검증 기록](../reviews/java-only-publication-runtime-review.md).


2026-12-01 실행 보충: Java 105건(실 Redis, 생략 0), 배포 도구 59건과 이미지/전환/복귀 검사를 통과했다. Java 승인 HTTP의 합성 응답을 실제 웹 파서와 공개 웹 빌드의 두 화면에서 확인했다. ECR digest 게시와 SSM 운영 교체, 외부 HTTPS/CORS 인수도 완료했다. 운영 실제 데이터는 아직 없으므로 Gemini 실호출·사람 승인 ready 공개는 미검증이다. [상세 실행 결과](../reviews/java-only-publication-runtime-review.md).


2026-12-01 비웹 실증 보충: 실제 수집 시작에서 웹 SecurityConfig의 CORS 의존성 오류를 확인했다. Servlet 조건과 비웹 컨텍스트 종료, 전체 컨텍스트/운영 이미지 시작 회귀를 추가했다. 원격 시험과 실공시 재수집 결과는 별도로 확인한다. p.12의 환경 통합 검증 사례이며 아직 실모델 승인 공개 성공을 뜻하지 않는다. 검색은 [BM25·벡터 후속 범위](../briefing/hybrid-retrieval-next.md)로 계획하고 구현/품질 완료와 구분한다.


2026-12-01 실공시 수집: Java/ECR 이미지로 CAMT 문서 1건/청크 184건을 저장했다. Gemini 첫 생성은 기존 출력 검증에서 거부돼 미저장·미공개였다. 공개 한도 1000자를 생성 파서/지침과 맞추고 거부 사유를 분리하는 회귀를 추가했다. 실제 재생성·사람 승인 공개는 아직 미검증이다(p.12/p.13).


2026-12-01 실증: Java/ECR 수집(공시 1건/184청크)→Gemini→DRAFT 1 생성과 Java inspect의 근거 해시 검사가 성공했다. 실제 DRAFT가 있어도 API/웹 본문은 비공개다. 사용자 공개 승인 및 승인 후 인수는 남아 있다. Java108/웹단위33·브라우저22 시험 성공과 실제 내용 품질/운영 승인 성과를 구분한다(p.6/p.12/p.13). 자세한 SHA와 실행은 Review.md. BM25·벡터는 계획이다.

2026-12-01 검색 개선 실행안: docs/briefing/hybrid-retrieval-next.md에 OpenSearch BM25·다국어 임베딩·Java RRF, 원본 DB 재검증, 색인 세대 전환, 평가 세트·단계별 채택 기준을 구체화했다. p.6/p.12/p.13의 정합성·실연결·품질 질문에 대한 설계다. 이번에는 문서만 변경했으며 검색 코드·인프라·초안 승인 상태는 변경하지 않았다. Recall/nDCG·지연 목표는 미달성 제안이고 검색 품질 개선 실적으로 쓰지 않는다.

2026-12-01 OpenSearch 구현: 사용자가 검색 엔진을 확정했다. Java BM25/vector/RRF, 시점별 불변 색인, DB 근거 재검증과 생성-저장 트랜잭션 분리, 실제 엔진 CI를 추가했다. p.6/p.12/p.13 적용 범위다. 코드 추가와 CI 실행 결과·Gemini 실제 의미 검색 품질·운영 배치를 구분하며 현재 후자는 미검증이다. 상세는 docs/briefing/opensearch-operator-runbook.md.

2026-12-01 OpenSearch 첫 원격 결과: 실제 OpenSearch 3.10.0 CI(46610173764)에서 3건, 실패/오류/생략 0건을 확인했다. BM25의 기존 512개 밖 근거 회수, 합성 벡터/RRF→미승인 Java 초안, 원문 변조/준비 중 수정본 차단이다. 실제 임베딩 품질·운영 배치는 검증하지 않았다. Spring 전략 선택과 인용 INSERT 실패 시 초안 롤백 회귀도 추가해 최종 CI에서 확인한다.

2026-12-02: 로컬 우선 개발 원칙을 AGENTS에 기록했다. Windows 한글 경로의 Gradle 인수 인코딩과 Java 21 Mockito attach 설정을 수정해 관련 12개 시험·JAR을 로컬에서 통과했다. p.12 환경 검증 사례다. Ubuntu Docker에서 실제 Redis/OpenSearch 전체 시험은 현재 셸의 WSL E_ACCESSDENIED로 미실행이다. Gemini 99/184청크 이후 429에 대한 bounded retry 코드는 시험했으나 실자료 재색인·초안 생성 성공은 아직 없다(p.13). Review.md 및 deploy/local/verify.sh를 참조한다.

2026-12-02 로컬 실엔진 보충: 사용자가 실행한 Ubuntu 검증은 Redis/OpenSearch 준비 이후 gradlew의 CRLF로 시험 시작 전에 실패했다. .gitattributes로 gradlew/셸 LF를 고정하고 기존 파일도 정상화했다. 이후 Windows Java가 Ubuntu loopback의 Redis/OpenSearch를 사용한 전체 test 114건과 opensearchTest 및 JAR이 성공했다(work/tools/local-full-validation.log). JUnit 개별 합계와 로컬 Docker 이미지 빌드 결과를 확인한 뒤 push한다. 이 기록은 아직 로컬 이미지 빌드/CI/실자료 재생성 성공을 뜻하지 않는다(p.12 환경 재현).

2026-12-02 로컬 최종 검증: Ubuntu Docker의 build/local-validation.log에서 LOCAL_VALIDATION_PASSED를 확인했다. Java 114건·실제 OpenSearch 3건 모두 실패/오류/생략 0, JAR과 shockgraph-api:local-validation 이미지 빌드 성공이다. 로컬 manifest list sha256:9a999b118d0959394940a0374f603057a8503312e28e69b96b77c6ce943fad2f. Windows 동일 시험·JAR도 통과했다. p.12의 환경 연결을 로컬에서 추가 실증했다. CI/ECR 게시·운영 재색인·Gemini 초안 생성은 다음 단계이며 성공으로 선기록하지 않는다.

2026-12-02 실자료 인수: 로컬114+3건/이미지→#47병합→ECR/SSM 배포→실제 CAMT184청크 Gemini 임베딩·OpenSearch 고정 색인→한국어 Hybrid검색·Gemini DRAFT2 생성과 Java 근거검사까지 성공했다. 원문/해시/실행ID는 Review.md. p.6/p.12 실연결 근거다. sales pipeline의 '판매망' 번역은 수정이 필요해 DRAFT2를 승인하지 않았다(p.13 내용품질). 승인후웹 ready·전체 검색품질·비용은 미검증이다.

2026-12-02 번역 품질 수정: p.13 품질 질문을 DRAFT2의 실제 `sales pipeline` 오역에 적용했다. Java 생성 지침은 실적과 경영진 전망을 분리하고 수주 잔고와 영업 파이프라인을 구분한다. 동일 오역이 재발하면 초안 저장 전에 거부하는 시험을 추가했다. 이것은 알려진 표현의 회귀 방지이며 모델의 모든 의미 오류를 검출하지는 못한다. 실제 새 초안·원문 대조 결과는 별도 기록한다.

2026-12-03 실제 재생성: p.12의 로컬 Java 115건·OpenSearch 3건, #49 CI, ECR/SSM 배포를 거쳐 같은 CAMT 공시의 새 Gemini DRAFT3를 생성했다. p.13 내용 대조에서 매출 증가와 경영진 전망을 분리했고 sales pipeline의 '영업 파이프라인' 번역을 SEC 원문과 확인했다. 인용 두 청크의 해시 검사가 성공했다. 이는 한 공시이며 자동 품질 보증이나 공개 승인은 아니다. 로컬 Ubuntu Docker 이미지 재검증은 미통과다.

2026-12-03 수치 복원: 원본 AI p.13의 모델 형식과 실제 사용 가치 질문을 CAMT DRAFT3의 수치 누락에 적용했다. 생성 지침에 기간·매출·비교·경영진 전망을 요구하고, p.6의 근거 정합성 원칙에 따라 인용 청크에 없는 숫자·단위는 저장 전에 거부한다. 관련 로컬 시험 15건·JAR과 Ubuntu Docker의 전체 Java 117건·OpenSearch 3건·이미지가 통과했다. CI·실모델 내용 품질은 별도 확인한다. 원본 자료가 이 금융 숫자 검사나 토스증권 AI 요약 구현을 제시한 것은 아니다.

2026-12-03 구조화 인사이트: p.6 정합성은 원문/본문 해시와 REVIEW 상태 조건부 승인, p.12 계약은 공개 GET·미승인 404·CORS 시험에 적용했다. p.13은 결정적 수치 추출과 모델의 fact 참조 형식 검증에 한정한다. 신규 합성 경로 9개/JAR 통과 후 10개·전체 로컬 검증 진행 중이며 실제 Gemini 내용 품질은 미검증이다. 상세는 Review.md와 structured-insight-runbook.md.

2026-12-03 로컬 최종 결과: build/local-validation.log의 LOCAL_VALIDATION_PASSED 확인. Java 127개·실제 OpenSearch 3개 모두 실패/오류/생략 0, 실행 JAR·Docker 이미지 성공. 이미지 manifest list sha256:9053a7e95f907439669d4b88c3e8128f9afa39e2d90e60ea1bd708f03f2c088c. 신규 집중 시험은 10개다. 실제 Gemini 공급자 호출·내용 승인·운영 배포는 이 결과에 포함되지 않는다.

2026-12-04: 실제 Gemini 응답 거부를 확인하고 p.13 형식 검증 실패에 한 번만 재작성하는 경로를 추가했다. 실패 응답 비저장과 공급자 오류 미재시도는 p.6/p.12 경계를 따른다. 집중 12개/JAR 통과, 전체 로컬/CI·실모델 수정 성공은 아직 미확인이다.

2026-12-04 사용자 지적 후 숫자 전면 금지를 철회했다. p.13 정보 품질 질문을 본문 매출·증감률 표시로 적용하고, InsightNumberRenderer가 원문 값과 동일 기준 비교를 문장에 넣는다. p.6 계산 카탈로그·본문 저장, p.12 생성→승인→공개 시험을 추가했다. 의미·증가/감소 방향 검토와 실제 Gemini 인수는 별도이며 검증 결과는 Review.md 최신 기록을 따른다.

2026-12-04 계획 대조: 사용자 MD의 누락을 G01~G12로 기록하고 기업별 핵심 fact·전망/EPS/사업부, 문서별 세 주제 Hybrid 검색, 원문 추적과 생성/철회를 보완했다. p.6의 정합성 질문은 V6 run/lease·V7 parser 버전·해시 확인에, p.12는 registry/실제 엔진 연결 시험과 미승인/철회 GET에, p.13은 누락 gate와 숫자 설명에 적용한다. Java 집중78/JAR 통과, 전체 로컬/CI·실자료 품질은 후속 증거 확인 전까지 미완료다.

최종 로컬: Java188/OpenSearch4, 실패/오류/생략0, JAR/Docker 성공. p.12의 실제 연결은 두 기업 registry·불변 세대·문서 필터·세 검색 모드 평가의 합성 벡터 인수까지다. 실제 Gemini 임베딩의 검색 개선율과 최종 요약 품질은 검증하지 않았다.

## 2026-12-04 두 기업 초안 반복 절차

변경 구조·선택 이유·검증·미검증 범위는 [자동 갱신 지침](../briefing/automatic-insight-refresh.md)에 기록했다. Java InsightRefreshRunner가 기존 수집/정량 추출/검색/생성 서비스를 조합하고 승인 함수는 호출하지 않는다. 새 고정 SSM/OIDC 환경과 digest 실행으로 서버 빌드를 피하고 CI 출력은 식별자·해시·finding 수로 제한한다.

Learner's High 대조: DB 정합성 p.6과 AI 비용/품질 p.13의 질문을 문서별 snapshot 재사용·입력별 초안 중복 제어·실패 격리·공개 전 검토에 적용했다. 새 브로커/분산 트랜잭션이나 독립 모델 품질 검증을 구현했다고 주장하지 않는다. Java 집중 시험과 JAR은 통과했으며 전체 로컬/실제 OpenSearch·인프라 시험/CI·새 AWS 실행은 아직 미검증이다.

2026-12-04 17:12 KST 로컬 최종: Java193/OpenSearch4 모두 실패·오류·생략0, 자동화 인프라5개, JAR·Docker 및 LOCAL_VALIDATION_PASSED 확인. 로컬 manifest list sha256:21db741ae533ca90fc1b5a482d4e05c80d34e7c668260b94defff49d944ea52d. 원격 CI·새 자동화 SSM/OIDC 설치/예약 실행은 아직 미검증이다.
# 기업별 수집 실패 격리 대조 — 2026-12-05

원본 p.12 장애 시험과 p.6 상태 정합성 질문을 `InsightRefreshRunner`의 기업별 수집/준비 오류 경계, `KeywordReadinessService`의 종목별 트랜잭션, runner/retrieval 회귀 시험에 연결했다. [상세 리뷰](../reviews/issuer-refresh-isolation-review.md). 최초 실행 제한 이후 사용자 PowerShell의 2026-12-05 13:00:07 KST XML에서 runner8/retrieval6, 합계14개 실패·오류·생략0을 확인했다. 모의 수집/모델과 H2 시험이며 실제 운영 복구 성공이나 원본 기술의 복제를 주장하지 않는다.

## 비실적 공시 선택의 오류 경계 — 2026-12-05

p.6은 hasQuarterlyResults의 원문/청크 해시 확인과 종목별 준비 트랜잭션, p.12는 선택 회귀의 수정 전3건 실패와 수정 후8건 통과, p.13은 비재무 원문의 생성 거부에 연결했다. Java 전체205/OpenSearch4(실패·오류·생략0)와 인프라5개 통과. 실제 엔진 시험도 합성 벡터/공시형 입력이며 실모델 의미 품질을 입증하지 않는다. [상세 기록](../reviews/pr54-review-fixes-review.md).

## 실제 원문 기반 통합 검증 — 2026-12-07

p.6 원문/청크 해시 및 생성 정책 버전, p.12 실패 회귀 재실행/원문 해시 고정 감사, p.13 수치 토큰의 정확한 사실 참조 연결을 보완했다. 통합 집중98개·JAR·인프라5개가 통과했다. 실제 원문에서 CAMT30/SPCX66 facts를 추출하고 주요 값11/14개를 대조했다. 전체 엔진·Docker·새 CI·실제 Gemini 의미/공개·자동화 검증 완료를 뜻하지 않는다. [상세 리뷰](../reviews/pr54-real-source-integration-review.md).

2026-12-07 09:26 KST 로컬 최종: Ubuntu Docker 연결 후 이 통합 트리의 verify.sh를 직접 실행했다. Java213·실제 OpenSearch4 모두 실패·오류·생략0, 인프라5개, JAR·Docker 및 LOCAL_VALIDATION_PASSED를 확인했다. 로그 build/local-validation.log, 로컬 이미지 manifest list sha256:f523daea72877794d3072eb44885e68a4d6116c17b21091e905d4a217863c9ca. 초기 WSL 접근 제한은 승인된 실행으로 해소했다. 새 원격 CI·운영 콘텐츠/배포/자동화 인수는 별도다.

## 자동 갱신 SSM 변수 해석 오류 — 2026-12-07

실제 설치에서 Docker Go template가 SSM 변수로 해석돼 실패했다. 고정 helper를 동일 바이트의 base64 payload로 전달하도록 renderer를 보완하고 원본 동일성·이중 중괄호 부재·구문 회귀를 추가했다. 로컬 계약6개 통과이며 Java/Docker 입력은 PR54 전체213/OpenSearch4 검증과 같다. 권한·실행 로직은 바꾸지 않는다. [오류·구조·검증·남은 조건](../reviews/insight-refresh-ssm-render-review.md).

Learner's High 대조: p.12의 모의 검사와 실제 서비스 검증을 구분해 재현을 회귀로 추가했다. 실제 자동 실행은 별도 인수다.

## 실제 초안의 위험 근거·필수 설명 보완 — 2026-12-07

실제 CAMT REVIEW의 중요 설명 누락2건·위험 본문 검색 누락과 SPCX claim 검증 거부를 확인했다. 세 주제 하이브리드 검색에서 내용 없는 위험 제목을 제외하고, 공개 검사와 같은 필수 사실 목록·한 번의 coverage 재작성·고정 거부 이유를 추가했다. 모델 최대2회·수치/기간/근거/승인 경계는 유지한다. [파일·오류·설계·시험·미검증 범위](../reviews/insight-generation-completeness-review.md). 집중95개/JAR 통과, 전체 로컬/새 실제 모델·공개·자동화 인수는 별도다.

Learner's High 대조: p.12 실제 실패의 회귀와 재실행, p.13 근거·내용 충분성과 제한된 재작성, p.6 입력 중복 방지·무결성 보존에 연결했다. 실제 검색 품질 성과는 합성 벡터 시험으로 주장하지 않는다.

2026-12-07 09:54 KST 로컬 최종: Java216/실제 OpenSearch4 모두 실패·오류·생략0, 인프라6개·JAR·Docker·LOCAL_VALIDATION_PASSED. 보존 로그 work/tools/insight-completeness-local-validation-20261207.log. 로컬 manifest list sha256:8bf49f0966483da218102e31db5bb7f8425801e054d9f5266c11c57cb6aeb9f8. 실제 고정 CAMT 색인의 진단용 BM25 질의에서도 위험 본문234/235가1/2위, 제목210은4위였다. 이 단일 질의의 BM25 결과를 전체 하이브리드/Gemini 품질 개선 성과로 표현하지 않는다. 새 실제 생성과 내용·공개·자동화 인수는 별도다.

## 실제 자동 갱신의 목적 판별·벡터 재사용·표현 보완 — 2026-12-07

CAMT finding0 초안 생성과 SPCX 사건성8-K 선택 실패를 실제 실행에서 확인했다. 제한된 사건 목적 판별·발행인/무결성 차단, 검증된 동일 텍스트 벡터의 재사용과 새 원문 출처 보존, 수치/전망 조건 검증 후 제한된 한국어 표현 정리를 추가했다. [파일·근거·설계·오류 정정·시험·남은 인수](../reviews/current-report-and-embedding-reuse-review.md). 표현 수정 전 전체234/OpenSearch4·인프라6·JAR·Docker 통과, 최종 결과는 별도 기록한다.

Learner's High 대조: p.6 원문 버전과 계산 재사용 정합성, p.12 실제 실패/변조/재사용 회귀, p.13 수치·전망 조건과 사람 검토 경계를 적용했다. 실제 비용/시간 개선과 콘텐츠 공개는 검증 전 완료로 표현하지 않는다.

2026-12-07 14:10 KST 최종 로컬: Java237/실제 OpenSearch4 모두 실패·오류·생략0, 인프라6개·JAR·Docker·LOCAL_VALIDATION_PASSED. 보존 로그 work/tools/event-selection-vector-cache-final-validation-20261207.log. 로컬 manifest list sha256:5eea22a35e5de4c74bb0c68d9bdde221b5c2dc5162a9b5c428269b20ade39aab. 실제 엔진의 합성 벡터 자료에서 재사용14/신규0→재사용14/신규1, 재사용36/신규0→재사용36/신규1을 확인했다. 새 출처 ID/해시 반환도 확인했으며 실제 Gemini 비용/시간 결과와 구분한다. 원격 CI·새 운영 실행·정확한 콘텐츠 승인/공개·프론트 인수는 후속 기록한다.

2026-12-07: 실제 자동 실행에서 SPCX 수치 검증 실패와 상세 진단 공백을 관찰했다. 고정 오류 코드만 비공개로 기록하고, 숫자·기간을 서버 토큰으로 작성하게 지시하는 변경은 [리뷰](../reviews/insight-numeric-generation-diagnostics-review.md)에 기록한다. p.9~10/12/13 연결이며 실제 모델 재생성 성공은 후속 확인한다.

2026-12-07 후속: 지시 변경 후에도 SPCX NUMBER_GROUNDING이 재현됐다. 공시 유형도 숫자로 거부하는 단위 재현과 제한된 숫자/필드 진단을 추가한다. [리뷰](../reviews/source-form-number-context-review.md), p.9~10/12/13. 실제 원인 문자열·모델 성공은 후속 확인이다.

2026-12-07: 자동 작업 success에도 SPCX 누적 지표7개 누락이 있어 미공개로 유지했다. [분기·누적 커버리지 리뷰](../reviews/quarter-ytd-insight-coverage-review.md), p.12/13/9~10. 필수 기간·값 체크리스트와8개 하이라이트, 투자/현금 구분 및 검색 문맥을 보완한다. 실제 재생성 인수는 후속 확인한다.

## 2026-12-08 뉴스 수집·시장 계산

원본 §3.1/4/7에 이미 Alpaca 설계가 있었음을 확인하고 공급자 재질문을 정정했다. Java 원본 캡처/정정·재수집 구분/BigDecimal 시장 계산을 [기능 리뷰](../reviews/alpaca-news-capture-review.md)에 기록한다. Learner's High p.6은 원본 무결성과 버전 분리, p.12는 페이지/시간/종목/수치 경계 시험, p.13은 생성 단계의 근거 검증과 연결한다. AI 뉴스 요약·공개·실자료 품질·운영 자동화는 후속 검증이며 이번 로컬 구현만으로 완료라 쓰지 않는다.

2026-12-08 로컬 최종: Java272(뉴스27 포함)/실제 OpenSearch4/인프라6/JAR/Docker 성공, 실패·오류·생략0. [상세 리뷰](../reviews/alpaca-news-capture-review.md). CI·실자료 뉴스/공개/자동화 완료와 구분한다.

## 2026-12-08 뉴스 공개 연결의 적용 근거

p.6 불변 캡처/별도 관측·원본 재검증(DailyStore/VerifiedNewsCapture), p.9~10 고정 실패 코드와 사용 정책 reference, p.12 DailyBriefingFlowTest/DailyHttpIntegrationTest/NewsOpenSearchIntegrationTest, p.13 DailyNumberCatalog/생성 검증/해시 승인으로 연결했다. 실제 MySQL 동시성·증분 checkpoint/영속 색인 job·실제 Gemini 품질/공개 성과는 아직 근거가 아니다. [이번 리뷰](../reviews/daily-news-publication-review.md), [새 명세 대조·후속 계획](../daily/news-ingestion-follow-up-plan.md).

## 2026-12-09 로컬 수집 안정성 추가

p.6/p.12 실제 MySQL8.4의 승인·조회·전체 rollback·동시4개 import를 시험했다. 첫 동시 수집 DuplicateKeyException 재현 뒤 DailyStore의 제한된 새 트랜잭션 재시도를 수정했고 집중3개가 통과했다. p.9~10 HTTP 본문까지의40초/2MB 예산, p.12 로컬 HTTP server7개, p.13 외부 호출 비용을 DB 재시도와 분리했다. 클래스/실패/최종 검사 근거는 [리뷰](../reviews/local-news-ingestion-reliability-review.md). 미구현 checkpoint/job lease·실제 제공자 성공·배포·계정 정지 원인은 증명하지 않는다.

## 2026-12-09 증분 수집·비동기 색인

p.6: NewsRepository의 page/기사/job 원자성·checkpoint CAS/lease fence·최초 관측 보존. p.9~10: provider cooldown, checkpoint/job 대기 및 문서 embedding 예약 지표. p.12: NewsIngestionMySqlTest/NewsSystemIntegrationTest에서 실제 MySQL/OpenSearch의 경쟁/만료 회수·rollback·외부 색인 후 재처리·asOf/권한/해시 경계를 확인한다. p.13: 검증된 chunk/model cache·명시 예산, 기존 숫자/승인 계약 유지. 코드·오류·정확한 결과는 [리뷰](../reviews/incremental-news-indexing-review.md). 원본이 이 특정 구현을 제시했다는 귀속이나 실자료 성능/사업성 증거로 사용하지 않는다.
