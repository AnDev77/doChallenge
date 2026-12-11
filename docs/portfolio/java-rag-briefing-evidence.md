# 포트폴리오 근거: Java 공시 RAG 브리핑

2026-12-11 실자료 근거: 실제 Alpaca 기사13개를 저장·색인하고, Gemini Flash로 SPCX 검토 초안을 생성했다. raw 캡처 SHA와 독립 Decimal 검산, 수치 참조23개·인용14개를 대조했고 동일 입력 재실행의 결과 재사용을 확인했다. 실제 Spring proxy의 의존성 직접 접근 실패를 getter/주입 bean 회귀로 수정하고, 원문 숫자·한국어 단위·월/영어 수사·본문 인용·검토 의견 해시/배경 분류를 보완했다. Java315/MySQL13/OpenSearch5/뉴스 통합10/인프라11/JAR/Docker와 WSL prod 프로필 인수를 통과했다. [실자료 기능 리뷰](../reviews/actual-news-local-acceptance-review.md)를 근거로 쓴다. CAMT는 피드0건인데 외부 보도가 존재하는 커버리지 빈틈을 확인했고 실제 원인 설명의 완료로 쓰지 않는다. 사용자 공개·원발행 시각 자동 정규화·등락 인과 규명·원격 CI·운영 배포 성과로 확장하지 않는다.

2026-12-11 추가 근거: 증분 뉴스의 검색 결과를 기사 버전·문단·검색 계약·완료 fence로 고정하고 생성 식별자에 포함했다. 실제 MySQL/OpenSearch 집중 시험에서 요약의 원문 숫자·관측 등락률·승인 조회와 정정/변조 경계를 확인했다. 이는 합성 입력의 로컬 통합 결과이며 실제 Alpaca/Gemini 품질·사용자 공개·등락 인과 규명 성과는 아니다. 최종 검증은 [기능 리뷰](../reviews/incremental-daily-briefing-review.md)와 구분해 인용한다.

기준일: 2026-11-20. 이 문서는 실제 구현/시험과 아직 확인하지 않은 결과를 분리해 포트폴리오 문구를 갱신하는 곳이다. Learner's High 원본 질문과의 기술 비교는 [개발 대조 기록](../references/learners-high-development-log.md)에 따로 기록한다.

## 이번 단계의 사실

| 문제·선택 | 확인할 코드·시험 | 쓸 수 있는 범위 |
|---|---|---|
| 과거 시점에 없던 SEC 공시를 근거로 넣지 않기 | [검색](../../src/main/java/com/fitmeet/briefing/retrieval/EvidenceRetriever.java), [검색·버전 시험](../../src/test/java/com/fitmeet/briefing/retrieval/EvidenceRetrieverTest.java) | SEC 접수·시스템 수집 시각, 같은 accession/파일명의 최신 수집본 상태를 검색에 적용했다. 공식 수정 공시 간 관계까지 해결한 것은 아니다. |
| 손상·중복된 초안 승인 차단 | [청크 준비](../../src/main/java/com/fitmeet/briefing/retrieval/KeywordReadinessService.java), [초안 승인](../../src/main/java/com/fitmeet/briefing/publication/BriefingDraftService.java), [저장·승인 시험](../../src/test/java/com/fitmeet/briefing/publication/BriefingDraftServiceTest.java) | 해시·연속 청크 검사와 트랜잭션·조건부 승인을 구현했다. 의미 검증이나 실제 검토 UI는 아니다. |
| 모델 공급자 선택과 출력 계약 | [Spring AI 어댑터](../../src/main/java/com/fitmeet/briefing/generation/SpringAiBriefingModel.java), [생성](../../src/main/java/com/fitmeet/briefing/generation/BriefingGenerationService.java), [모의 모델 시험](../../src/test/java/com/fitmeet/briefing/generation/BriefingGenerationServiceTest.java), [공급자 선택 시험](../../src/test/java/com/fitmeet/briefing/generation/GeminiProviderContextTest.java), [설정](../../src/main/resources/application.yml) | OpenAI와 Gemini를 설정으로 선택할 수 있는 연결을 추가했다. 기본은 호출하지 않으며 실제 Gemini 결과는 미검증이다. |
| 승인 결과 공개 계약 | [Java 변환기](../../src/main/java/com/fitmeet/briefing/JavaBriefingPublication.java), [조회 컨트롤러](../../src/main/java/com/fitmeet/briefing/BriefingController.java), [계약 시험](../../src/test/java/com/fitmeet/briefing/JavaBriefingPublicationTest.java) | 승인된 DB 요약을 기존 웹 JSON 형식으로 바꾸고 인용 URL을 SEC HTTPS 원문으로 제한하는 코드를 작성했다. 실제 웹 공개·실자료 종단 결과는 이후에 기록한다. |
| 비웹 운영자 초안 실행·근거 확인 | [운영자 명령](../../src/main/java/com/fitmeet/briefing/operator/BriefingOperatorRunner.java), [작업 흐름 시험](../../src/test/java/com/fitmeet/briefing/operator/BriefingOperatorRunnerTest.java) | 수집 이후 Java 모델 초안 호출, 저장된 인용 본문 확인, ID·해시를 지정한 승인을 분리한 명령을 작성했다. 서버 접속자 신원 인증·실자료 호출·운영 사람 검토 완료를 증명하지는 않는다. |
| CAMT 종목 목록과 브리핑 계약 | [종목 목록](../../src/main/java/com/fitmeet/instruments/InstrumentCatalog.java), [HTTP 계약 시험](../../src/test/java/com/fitmeet/briefing/JavaBriefingHttpIntegrationTest.java), [한 종목 흐름](../../src/test/java/com/fitmeet/briefing/CamtBriefingFlowIntegrationTest.java) | Java 공개 모드에서 CAMT만 브리핑 가능으로 알려주고 합성 SEC 근거로 초안·승인 전후 GET을 검증한다. 실제 운영 화면 표시 주장은 배포 후 별도 확인한다. |
| Java 공개 공급자 선택 전달 | [단일 Compose](../../deploy/compose.yaml), [Blue/Green 구성](../../deploy/compose.bluegreen.yaml), [배포 절차](../../deploy/README.md) | 운영 `.env`가 `java`를 선택할 때만 Java 승인 결과 조회를 사용하도록 배포 설정을 추가했다. EC2에서 실제 설정을 전환하거나 실공시 결과를 공개한 증거는 아직 없다. |

## 현재 사용할 수 있는 문구

> SEC 공시를 수집해 원문과 청크의 해시를 보존하고, 접수·수집 시각을 함께 제한해 과거 시점의 근거를 검색하도록 구현했습니다. 생성 초안은 검색된 청크 ID에만 인용할 수 있고, 저장 전 재검색과 해시 확인을 거친 뒤 별도 승인 상태로 관리합니다. Spring AI의 공통 모델 경계로 OpenAI·Gemini 공급자 선택지를 구성했으며, 현재 자동 시험에서는 모델 응답의 형식·인용 오류가 초안 저장으로 이어지지 않는지 검증합니다.

## 결과가 나올 때까지 제외할 표현

- “Gemini로 공시 요약 품질을 검증했다”, “무료로 운영 중이다”, “모델 비용을 절감했다”: 실제 API 호출·비용·품질 비교가 없다.
- “사람이 검토한 브리핑이 사용자 화면에 제공된다”: 비웹 승인 명령과 선택형 Java 공개 GET 코드가 있어도 실자료 검토·운영 웹 연동의 증거가 없다.
- “Kafka 기반 비동기 생성”, “환각을 제거했다”, “금융 예측 정확도를 입증했다”: 해당 구현이나 의미 평가가 없다.

실제 모델 평가 후 같은 고정 자료의 성공/실패 건수, 근거 일치 판정 기준, 토큰·지연, 평가 날짜와 실행 환경을 채워 문구를 수정한다. 측정치가 없으면 개선율을 만들지 않는다.

## 2026-11-24 CAMT 기간 선택 변경

운영자 생성의 명시적 30일 검색과 저장 전 같은 기간 재검색, Java 공개 API의 `30d` 승인 결과·오래된 근거 `stale` 표기를 구현했다. 20일 전 접수·방금 수집한 **합성** 공시에 대한 시험을 추가했으며 원격 CI/실제 운영 결과는 별도로 확인한다. 실제 CAMT 공시를 DB에 수집하거나 Gemini 결과를 검토했다는 표현은 사용하지 않는다.

## 2026-11-24 운영 수집 자동화 준비

GitHub Actions → OIDC → 고정 SSM 문서 → Java CAMT 원문 수집 → 운영 MySQL의 한 청크 본문 확인 경로를 코드와 모의 시험으로 준비했다. 실제 계정의 IAM/SSM 설정·EC2 실행·SEC 데이터 수집은 아직 확인하지 않았다. 포트폴리오에서 “운영 자동 수집 중”이라고 쓰려면 첫 실제 실행 결과를 기록해야 한다.

### 2026-11-26 이미지 릴리스 구현 근거

운영 Compose에서 서버 빌드를 제거하고, 커밋 SHA·ECR digest·실행 이미지 ID를 연결하는 릴리스 CLI와 실패 시 이전 이미지 복구를 구현했다. 로컬/CI의 동일 release.json 계약과 모의 복구 시험이 근거다. 실제 AWS 업로드/배포 성공률·배포 시간 단축·무중단 배포 실적은 아직 작성하지 않는다.
# 2026-11-30 배포 자동화 추가 근거

GitHub Actions에서 검증한 이미지를 ECR digest로 게시하고 별도 수동 SSM workflow로 기존 EC2 API에 적용하는 코드를 추가했다. 신규 SSM 계약 시험 6개를 Windows에서 확인했다. 실제 AWS 역할 생성·ECR push·운영 교체·공개 서비스 인수는 미검증이다. 연구·예측은 첫 배포 범위에서 제외한다. 자세한 절차: ../../deploy/production-release.md.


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

2026-12-02 후속 수정: 실제 초안에서 발견한 금융 용어 오역을 Java 지침·저장 전 검사·회귀 시험으로 다뤘다. 새 모델 결과의 원문 대조와 운영 공개는 실행 결과 확인 전까지 완료로 기록하지 않는다.

2026-12-03 실자료 재검증: #49 병합·CI·ECR/SSM 배포 후 같은 CAMT 공시의 DRAFT3를 생성했다. Java inspect가 인용 두 청크의 원문·메타데이터 해시를 검증했고, SEC 원문과 매출 증가·경영진 전망·sales pipeline 번역을 대조했다. 생성 후 공개 API는 미승인 본문을 숨겼다. 승인된 웹 ready 화면과 로컬 Ubuntu Docker 이미지 재검증은 완료하지 않았다.

2026-12-03 개선 진행: 공개 DRAFT3의 정보 부족을 확인해, 후속 Java 초안에 인용 근거에 있는 매출 값·비교 수치·경영진 전망을 담도록 지침과 수치 문자 검사를 추가했다. 관련 로컬 15건·JAR과 Ubuntu Docker의 전체 Java 117건·OpenSearch 3건·이미지 빌드가 통과했다. CI·실모델 초안·운영 공개 결과는 아직 이 변경의 성과로 기록하지 않는다. 숫자 일치는 금융적 의미 정확성이나 투자 판단의 검증이 아니다.

2026-12-03 구조화 인사이트: Java에서 iXBRL 문맥·CAMT 명시적 실적 문장을 BigDecimal fact로 추출하고, 생성·해시 승인·고정 공개 조회 경로를 구현했다. 합성 두 발행인에서 승인 전 비공개·원문/본문 변조 차단을 시험했다. 전체 로컬/CI·실제 Gemini·운영 배포는 미확인으로 남긴다. 투자 성과·모든 숫자 의미 검증·에이전트 완성으로 표현하지 않는다.

2026-12-03 로컬 최종 결과: build/local-validation.log의 LOCAL_VALIDATION_PASSED 확인. Java 127개·실제 OpenSearch 3개 모두 실패/오류/생략 0, 실행 JAR·Docker 이미지 성공. 이미지 manifest list sha256:9053a7e95f907439669d4b88c3e8128f9afa39e2d90e60ea1bd708f03f2c088c. 신규 집중 시험은 10개다. 실제 Gemini 공급자 호출·내용 승인·운영 배포는 이 결과에 포함되지 않는다.

2026-12-04: 실제 응답의 검증 거부에서 한 번의 수정 요청을 구현하고 합성 시험으로 저장 경계·호출 상한을 확인했다. 원문/검증 정책 완화나 자동 승인은 없다. 실제 Gemini 수정 성공과 전체 로컬/CI 결과는 별도 확인 대상이다.

2026-12-04 후속: 숫자 전면 금지로 정보가 사라지는 설계 오류를 수정 중이다. 원문 수치·기간과 서버 계산 증감률/%p를 본문에 표시하고 계산 기준을 확인하는 코드를 추가했다. 신규 시험·실제 모델·전체 검증 결과를 확인하기 전에는 개선 완료나 운영 품질 성과로 표현하지 않는다.

2026-12-04 계획 복원 근거: 사용자 계획과 코드의 누락을 대조하고 CAMT/SPCX 수치·전망·사업부/서비스 지표, 문서별 Hybrid 검색, 입력 해시·중복 실행과 철회 경로를 구현했다. 합성 HTML/모델을 이용한 Java 집중78개/JAR 통과를 확인했다. 원본 전체 HTML·Gemini 실제 요약 품질·검색 개선율·운영 공개 성과는 검증되지 않아 이 성과에 포함하지 않는다. 개발 회귀40사례의 holdout 표기는 독립 품질 평가 실적이 아니다.

최종 검증 보충: 격리 Ubuntu Docker에서 Java188/OpenSearch4, 실패/오류/생략0, JAR·이미지 빌드까지 통과했다. 새 실제 엔진 시험은 registry/문서 범위·세 모드 평가 실행의 연결을 확인하며, 수치 근거의 의미 정확성이나 실모델 검색 성능 향상의 성과로 쓰지 않는다.

## 2026-12-04 두 기업 초안 반복 절차

변경 구조·선택 이유·검증·미검증 범위는 [자동 갱신 지침](../briefing/automatic-insight-refresh.md)에 기록했다. Java InsightRefreshRunner가 기존 수집/정량 추출/검색/생성 서비스를 조합하고 승인 함수는 호출하지 않는다. 새 고정 SSM/OIDC 환경과 digest 실행으로 서버 빌드를 피하고 CI 출력은 식별자·해시·finding 수로 제한한다.

Learner's High 대조: DB 정합성 p.6과 AI 비용/품질 p.13의 질문을 문서별 snapshot 재사용·입력별 초안 중복 제어·실패 격리·공개 전 검토에 적용했다. 새 브로커/분산 트랜잭션이나 독립 모델 품질 검증을 구현했다고 주장하지 않는다. Java 집중 시험과 JAR은 통과했으며 전체 로컬/실제 OpenSearch·인프라 시험/CI·새 AWS 실행은 아직 미검증이다.

2026-12-04 17:12 KST 로컬 최종: Java193/OpenSearch4 모두 실패·오류·생략0, 자동화 인프라5개, JAR·Docker 및 LOCAL_VALIDATION_PASSED 확인. 로컬 manifest list sha256:21db741ae533ca90fc1b5a482d4e05c80d34e7c668260b94defff49d944ea52d. 원격 CI·새 자동화 SSM/OIDC 설치/예약 실행은 아직 미검증이다.
# 기업별 갱신 오류 경계 보완 — 2026-12-05

`InsightRefreshRunner`의 수집/청크 준비 단계도 기업별 오류 경계로 이동하고 종목별 준비 배치 및 회귀 4개를 작성했다. 사용자 PowerShell 실행 후 XML에서 관련 집중14개 실패·오류·생략0을 확인했다(2026-12-05 13:00:07 KST). 모의 기업 수집 실패와 H2 트랜잭션 회귀 검증으로 표현할 수 있으나 전체 엔진 인수·실제 운영 장애 격리·콘텐츠 품질을 입증한 작업은 아니다. [검증 기록](../reviews/issuer-refresh-isolation-review.md).

## 비실적 공시와 추출 오류 구분 — 2026-12-05

일반 비재무 공시를 건너뛰는 경우와 미지원 재무 형식/발행인 불일치/원문·청크 변조로 중단할 경우를 구분했다. 수정 전 실제 회귀3건을 재현하고 수정 후 선택 시험8개를 통과했다. 기업별 실패 격리까지 포함한 Java 전체205/OpenSearch4(실패·오류·생략0), 인프라5개와 JAR 통과다. 모의 원문·H2와 실제 엔진의 합성 벡터 연결 검증이며, 실제 공시 요약의 숫자 정확도·Gemini 의미 품질·운영 복구를 검증했다는 표현은 제외한다. [상세 근거](../reviews/pr54-review-fixes-review.md).

## 실제 공시 추출 오류 통합 — 2026-12-07

실제 SPCX 원문의 사업부 표 문맥·재무 주석 단위·가정적 실적과 실제 실적 구분 및 유형자산 취득 현금유출을 보완하고, 검증된 숫자 토큰의 사실 참조 누락을 수정했다. 집중98개·JAR·인프라5개 및 실제 CAMT/SPCX 원문 주요 수치11/14개 대조를 통과했다. 전체 엔진/이미지·새 원격 CI·실제 Gemini 의미 정확도·두 콘텐츠 공개·자동화 운영 성과는 확인 전까지 완료형 표현에서 제외한다. [상세 근거](../reviews/pr54-real-source-integration-review.md).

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

2026-12-07 실제 관찰: PR57 배포 후 CAMT finding0, SPCX VALIDATION 실패. 동결 벡터 재사용280/신규0 및1336/신규7 확인. 숫자 검증 실패를 완료 사례로 쓰지 않는다. 생성 표현·고정 진단 코드 보완의 로컬/CI·재생성 결과는 [리뷰](../reviews/insight-numeric-generation-diagnostics-review.md)에 후속 기록한다.

2026-12-07: PR58 배포 후 자동 수집 newDocumentVersions0·동결 snapshot 재사용을 확인했으나 SPCX 숫자 검증 실패는 남았다. [공시 유형 숫자 경계 리뷰](../reviews/source-form-number-context-review.md)에 재현/보완과 실제 미검증을 기록한다. 첫 두 공개·완전한 자동화 성공으로 표현하지 않는다.

2026-12-07: PR59 실제 자동 생성은 CAMT finding0/SPCX finding7로 저장됐다. 이는 두 기업 품질 합격/공개 완료가 아니다. [분기·누적 보완 리뷰](../reviews/quarter-ytd-insight-coverage-review.md)에 지표7개·필수 값/기간 체크리스트·8개 하이라이트·현금/투자 구분을 기록한다. 실제 생성 성공과 사용자 공개는 별도 후속 근거가 필요하다.

## 2026-12-08 Alpaca 뉴스·시장 입력

기사 발행/수정/수집 시각과 원본/내용 해시를 분리하고, 기사 페이지 누락·한 캡처 내 수정·미래 자료·다른 종목을 거부하는 Java 수집기를 구현했다. 같은 feed/조정의 직전 거래일 수익률과 이전20세션 거래량 비율은 BigDecimal로 계산한다. [범위·시험·오류·미검증](../reviews/alpaca-news-capture-review.md). 실제 공급자 접근·AI 뉴스 설명 품질·공개 화면·수집 자동화 성공은 아직 포트폴리오 완료형 근거가 아니다.

2026-12-08 로컬 최종: Java272(뉴스27 포함)/실제 OpenSearch4/인프라6/JAR/Docker 성공, 실패·오류·생략0. [상세 리뷰](../reviews/alpaca-news-capture-review.md). CI·실자료 뉴스/공개/자동화 완료와 구분한다.

## 2026-12-08 뉴스 공개 연결의 적용 근거

p.6 불변 캡처/별도 관측·원본 재검증(DailyStore/VerifiedNewsCapture), p.9~10 고정 실패 코드와 사용 정책 reference, p.12 DailyBriefingFlowTest/DailyHttpIntegrationTest/NewsOpenSearchIntegrationTest, p.13 DailyNumberCatalog/생성 검증/해시 승인으로 연결했다. 실제 MySQL 동시성·증분 checkpoint/영속 색인 job·실제 Gemini 품질/공개 성과는 아직 근거가 아니다. [이번 리뷰](../reviews/daily-news-publication-review.md), [새 명세 대조·후속 계획](../daily/news-ingestion-follow-up-plan.md).

## 2026-12-09 로컬 수집 안정성 추가

p.6/p.12 실제 MySQL8.4의 승인·조회·전체 rollback·동시4개 import를 시험했다. 첫 동시 수집 DuplicateKeyException 재현 뒤 DailyStore의 제한된 새 트랜잭션 재시도를 수정했고 집중3개가 통과했다. p.9~10 HTTP 본문까지의40초/2MB 예산, p.12 로컬 HTTP server7개, p.13 외부 호출 비용을 DB 재시도와 분리했다. 클래스/실패/최종 검사 근거는 [리뷰](../reviews/local-news-ingestion-reliability-review.md). 미구현 checkpoint/job lease·실제 제공자 성공·배포·계정 정지 원인은 증명하지 않는다.

## 2026-12-09 증분 수집·비동기 색인

p.6: NewsRepository의 page/기사/job 원자성·checkpoint CAS/lease fence·최초 관측 보존. p.9~10: provider cooldown, checkpoint/job 대기 및 문서 embedding 예약 지표. p.12: NewsIngestionMySqlTest/NewsSystemIntegrationTest에서 실제 MySQL/OpenSearch의 경쟁/만료 회수·rollback·외부 색인 후 재처리·asOf/권한/해시 경계를 확인한다. p.13: 검증된 chunk/model cache·명시 예산, 기존 숫자/승인 계약 유지. 코드·오류·정확한 결과는 [리뷰](../reviews/incremental-news-indexing-review.md). 원본이 이 특정 구현을 제시했다는 귀속이나 실자료 성능/사업성 증거로 사용하지 않는다.
