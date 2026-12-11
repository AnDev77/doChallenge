# 2026-12-01 현재 적용 보충

2026-12-11 실자료 종료: p.6 검토 의견의 input/search hash·별도 revision·같은 결과 재사용, p.12 실제 Repository proxy/Java315·MySQL13·OpenSearch5·뉴스10·WSL prod 인수, p.13 제공본문 수치23개 참조/인용14개·연도/주체/시점 의미 대조를 확인했다. CAMT 공급 범위 빈틈·publisher 전문 접근/자동 시각 정규화·공개/인과는 미완료로 남긴다. 구체적인 실패/수정/범위는 [실자료 리뷰](../reviews/actual-news-local-acceptance-review.md)에 있다.

2026-12-11 실제 연결 보충: p.12 질문에 따라 직접 생성한 테스트 저장소와 실제 Spring @Repository proxy의 차이를 검증했다. 실제 수집 기사13개는 유지하고 private 의존성/getter·proxy 회귀·prod 주입 bean 인수를 추가했다. [실자료 리뷰](../reviews/actual-news-local-acceptance-review.md)의 최종 인수와 합성 통과를 구분한다.

2026-12-11 p.6/p.12/p.13: [증분→Daily 연결 리뷰](../reviews/incremental-daily-briefing-review.md). 선택 버전/문단/fence·모델 계약의 고정과 generation hash, 원본 정정/제한 재검증을 추가했다. 실제 MySQL/OpenSearch 집중 통과와 최종 회귀·실자료 인수는 구분한다. 실제 검색 품질/등락 인과/모델 비용 개선 수치는 주장하지 않는다.

Python BriefingGateway와 내부 토큰 전달은 제거됐다. 아래 p.7/p.8/p.11의 게이트웨이 설명은 과거 구현 대조다. 현재 경로는 Java 승인 DB → 공개 GET이며 [최신 리뷰](../reviews/java-only-publication-runtime-review.md)에 p.6 정합성과 p.12 계약 검증을 기록했다. Compose의 예전 provider 값은 고정 SSM v1/이전 이미지 복귀 호환용이고 새 앱은 읽지 않는다.

# Learner's High 서버 3기: ShockGraph Java 구현 대조표

기준: 2026-11-19 KST, `doChallenge` main의 코드와 시험. 원본은 사용자가 제공한 Viva Republica, *Learner's High 서버 3기 세션자료* PDF 17쪽이다. [2026-10-27 적용 계획](toss-learners-high-server-3-adoption-plan.md)은 당시 제안이며 이 표는 **현재 Java 구현**을 확인하는 용도다. 원본은 기술 문제와 선택지를 소개한다. 아래 코드는 토스의 코드를 이식하거나 동일한 규모를 재현한 결과가 아니라, 그 질문을 우리 요구사항에 맞춰 푼 사례다.

## 지금 “참고해서 적용했다”고 설명할 수 있는 내용

| 원본의 질문 | 우리 문제·적용한 판단 | 코드·검증 근거 | 정확한 범위 |
|---|---|---|---|
| DB/Storage p. 6: 정합성과 중복 처리 | 같은 SEC 원문의 중복 저장은 DB 유일 제약과 원문 해시로 제어하고, 청크의 순서·해시를 확인한 배치만 검색 준비 상태로 바꾼다. 초안과 인용도 한 트랜잭션으로 묶고 승인은 상태·해시 조건부 갱신으로 중복 승인을 막는다. | [V3](../../src/main/resources/db/migration/V3__rag_source_documents.sql), [수집 저장](../../src/main/java/com/fitmeet/briefing/ingestion/FilingDocumentRepository.java), [준비 검증](../../src/main/java/com/fitmeet/briefing/retrieval/KeywordReadinessService.java), [초안 승인](../../src/main/java/com/fitmeet/briefing/publication/BriefingDraftService.java), [롤백 시험](../../src/test/java/com/fitmeet/briefing/retrieval/EvidenceRetrieverTest.java), [승인 시험](../../src/test/java/com/fitmeet/briefing/publication/BriefingDraftServiceTest.java) | 단일 MySQL의 경계다. 원문 파일과 DB의 이기종 트랜잭션, Kafka 소비의 멱등성·exactly-once는 구현하지 않았다. |
| Cache p. 5: 원자적 처리·정합성 | 종목 채팅의 회원별 분당 게시 제한은 Redis Lua `INCR`+`EXPIRE`로 한 번에 검사한다. 최근 메시지 캐시는 최대 30건·6시간 TTL을 사용하고 실패 시 DB 조회 경로로 돌아간다. | [게시 제한](../../src/main/java/com/fitmeet/financechat/RedisFinancePostLimiter.java), [Redis 통합 시험](../../src/test/java/com/fitmeet/financechat/RedisFinancePostLimiterIntegrationTest.java), [최근 메시지 캐시](../../src/main/java/com/fitmeet/chat/infrastructure/RedisChatRecentMessageCache.java) | 금융 브리핑 캐시나 Redis를 원본 저장소로 쓰는 구조가 아니다. 캐시 hit rate·부하 개선 수치는 아직 없다. |
| Network p. 7 / MSA p. 8: 타임아웃·연쇄 장애 | 공개 브리핑의 기존 Python 조회 경계에 접속/읽기 시간 제한, 동시 호출 8개 제한, 64KiB 응답 제한, 실패 상태 반환을 둔다. | [BriefingGateway](../../src/main/java/com/fitmeet/briefing/BriefingGateway.java), [게이트웨이 시험](../../src/test/java/com/fitmeet/briefing/BriefingGatewayTest.java) | Java RAG 공개 조회 전환은 아직 아니다. circuit breaker, service mesh, 분산 tracing, 운영 부하 측정은 없다. |
| 보안/인증 p. 11: 인증 방식과 호출자 통제 | 회원 인증은 JWT 기반이다. STOMP 연결·구독·전송은 서버에서 확인한 주체와 목적지를 기준으로 제한하고, 브리핑의 내부 토큰은 브라우저 요청에서 전달받지 않는다. | [STOMP 경계](../../src/main/java/com/fitmeet/common/security/ChatStompAuthInterceptor.java), [인증 경계 리뷰](../reviews/websocket-auth-boundary-review.md), [게이트웨이](../../src/main/java/com/fitmeet/briefing/BriefingGateway.java), [HTTP 보안 시험](../../src/test/java/com/fitmeet/briefing/BriefingHttpIntegrationTest.java) | mTLS·서비스 메시 정책·키 교체를 적용했다는 뜻이 아니다. |
| 테스트·마이그레이션 p. 12: 실제 연결과 전환 확인 | Flyway 버전 SQL, H2 MySQL 모드의 RAG 트랜잭션 시험, 격리 Compose에서 MySQL/Redis/SMTP/HTTPS 연결 스모크, Blue/Green 전환 실패 후 공개 경로 재검사, 스키마 게이트를 사용한다. | [V3/V4](../../src/main/resources/db/migration/), [검색 시험](../../src/test/java/com/fitmeet/briefing/retrieval/EvidenceRetrieverTest.java), [Compose 스모크](../../deploy/smoke_test.py), [전환](../../deploy/bluegreen.py), [스키마 게이트](../../deploy/bluegreen_readiness.py), [운영 검증 리뷰](../reviews/disposable-compose-acceptance-review.md) | PDF의 Testcontainers·shadow traffic·CDC를 적용한 것은 아니다. CI 합성 환경 검증이며 운영 MySQL, 실제 무중단 트래픽과 장애 복구 실증은 별도다. |
| AI p. 13: 모델 비용·품질 질문 | 모델 호출 전 근거가 없으면 호출을 막고, 출처 ID/시각/해시를 입력에 포함한다. 모델 출력의 JSON 형태와 인용 ID를 검사하고, 저장 전 근거를 재조회한다. 기본 공급자는 비활성화한다. | [생성 서비스](../../src/main/java/com/fitmeet/briefing/generation/BriefingGenerationService.java), [초안 저장](../../src/main/java/com/fitmeet/briefing/publication/BriefingDraftService.java), [생성 시험](../../src/test/java/com/fitmeet/briefing/generation/BriefingGenerationServiceTest.java), [생성 리뷰](../briefing/java-llm-draft-generation.md) | 원본이 RAG 인용/시점 격리를 제안한 것은 아니다. 이것은 원본의 품질·비용 질문에 대한 **우리의 설계**다. 실제 유료 호출, 문장 의미·숫자 대조, 승인자 인증과 공개 조회는 미검증/미구현이다. |

특히 `EvidenceRetriever.search`는 SEC 접수 시각과 **우리 시스템의 수집 시각**을 함께 제한하고, 같은 accession·파일명의 최신 수집본이 `PENDING`이면 이전 `READY`도 숨긴다([검색 코드](../../src/main/java/com/fitmeet/briefing/retrieval/EvidenceRetriever.java), [상세 설명](../briefing/java-keyword-retrieval.md)). 이는 p. 6의 정합성 질문을 금융 시점 재현에 맞춰 **독자적으로 확장한 판단**이다. SEC의 공식 수정 공시가 새 accession으로 제출된 경우의 옛 공시 숨김은 구현하지 않았다. 키워드 `LIKE` 검색의 512건 제한은 반환 후보 수 제한이지 MySQL 전체 스캔 방지가 아니다.

공개 조회의 정합성은 HTTP 200과 브리핑 상태를 구분해 판정한다. [단일 Compose](../../deploy/compose.yaml)와 [Blue/Green 구성](../../deploy/compose.bluegreen.yaml)은 `BRIEFING_PUBLIC_PROVIDER`를 전달하고 기본 `python`을 유지한다. `java` 전환 후에도 실제 승인 데이터가 없으면 `insufficient_sources`이며, 이 설정만으로 실공시·사람 검토·운영 공개가 입증되지는 않는다.

2026-11-24 추가: [운영자 생성](../../src/main/java/com/fitmeet/briefing/operator/BriefingOperatorRunner.java)과 [초안 재검증](../../src/main/java/com/fitmeet/briefing/publication/BriefingDraftService.java)에 동일한 명시적 기간을 전달하고, [공개 30일 조회](../../src/main/java/com/fitmeet/briefing/JavaBriefingPublication.java)는 근거의 SEC 접수 시각으로 기간과 `stale`을 판정한다. [합성 CAMT 흐름 시험](../../src/test/java/com/fitmeet/briefing/CamtBriefingFlowIntegrationTest.java)을 추가했으나 실제 서버 수집·모델 호출·공개 결과는 아직 확인하지 않았다.

2026-11-24 자동화 보충: [CAMT SSM 수집](../../deploy/camt_ingest/run.py)은 같은 Java 수집·준비 검사 경로를 반복 실행하고 SEC 원문 메타데이터·청크 한 건을 제한해 출력한다. [모의 시험](../../deploy/test_camt_ingest.py)은 이 고정 경로만 확인했다. 실제 운영 DB의 중복/무결성 결과는 첫 EC2 실행 전까지 미검증이다.

2026-11-26 배포 검증 보충(p. 12): [이미지 릴리스](../../deploy/image_release.py)는 로컬에서 빌드·스모크한 같은 이미지를 ECR에 올리고, 운영에서는 digest로 pull한다. [계약 시험](../../deploy/test_image_release.py)은 커밋/이미지 연결, 입력 거부, API만 교체하는 명령과 실패 복귀를 모의한다. [Compose CI](../../.github/workflows/deploy-smoke.yml)는 동일 이미지의 API 재생성과 DB/Redis 컨테이너 보존을 확인한다. AWS 실제 업로드·운영 복구와 DB 롤백을 입증한 것은 아니다.

## 아직 적용했다고 말하면 안 되는 내용

- **Kafka p. 4:** Java 브리핑 작업의 실제 producer/consumer, 영속 아웃박스, 재발행 멱등 키, DLQ, 순서·lag·rebalance 운영은 아직 없다. 현재 내부 생성 서비스는 동기 호출용이며 실행기도 없다.
- **Cache p. 5 / 성능 p. 9–10:** 금융 분석 결과 캐시, 원격/로컬 캐시 동기화, 프로파일러·실제 hit rate 및 p95 개선 측정은 없다.
- **MSA p. 8 / 시험 p. 12:** 회로 차단기, 서비스 메시, shadow traffic, CDC, Testcontainers는 없다. 격리 Compose 통과를 실제 운영 사고 대응으로 표현하지 않는다.
- **AI p. 13:** MCP 기반 에이전트 실행 환경이나 자동 운영 에이전트, 실제 모델 품질·비용 비교는 없다. PDF에 없는 출처 해시·RAG 세부 규칙을 토스의 기술로 귀속하지 않는다.

작업별 Learner's High 판단과 포트폴리오용 사실 문구는 각각 [개발 대조 기록](learners-high-development-log.md)과 [포트폴리오 근거](../portfolio/java-rag-briefing-evidence.md)에 분리해 남긴다.

## 개발할 때 갱신하는 법

매 기능 작업의 `Review.md`에 **Learner's High 대조**를 짧게 쓴다: `원본 주제·쪽 → 이번에 맞닥뜨린 문제 → 선택한 코드/시험 → 확인한 결과 → 남은 한계`. 직접 대응이 없으면 그 사실과 이유를 기록한다. 이 표는 **새 코드·시험으로 적용 여부가 달라질 때만** 해당 행을 갱신한다. 출시 전 계획, CI의 합성 검증, 운영 부하·데이터·실 모델 검증을 명확히 구분한다.

## 2026-12-03 구조화 인사이트 보충

p.6의 조건부 갱신은 StructuredInsightService.approve와 V5에서, p.12 계약은 StructuredInsightFlowTest/HttpTest에서 확인한다. 신규 합성 경로와 JAR 검증은 실제 SEC/Gemini 품질 검증과 구분한다. p.13의 형식 검증을 넘어선 의미 검토는 사람이 수행할 대상이다. 전체 로컬/원격 검증 결과는 Review.md의 최신 기록을 따른다.

2026-12-04 보충: InsightNumberRenderer와 StructuredInsightService는 본문 숫자 금지를 철회하고 원문 값·기간·동일 기준 비교 계산을 표시하는 경로다. InsightNumberRendererTest/StructuredInsightFlowTest의 새 검증 상태는 Review.md를 따른다. 이 수치 연결 설계는 p.13의 품질 질문에 대한 우리의 구현이며 원본에 제시된 토스증권 내부 요약 기술로 귀속하지 않는다.

2026-12-04 계획 복원: p.6은 V6 생성 입력 유일 키/lease·V7 파싱 버전과 원문/청크 해시에, p.12는 InsightSnapshotIntegrationTest의 실제 엔진 registry·문서 범위·세 모드 평가와 StructuredInsightFlowTest의 공개/철회에 연결했다. 로컬 Java188/OpenSearch4 및 JAR·Docker 성공이다. p.13의 의미·번역 품질과 실제 모델 검색 개선은 미검증이며 개발 회귀40사례를 독립 품질 평가로 표현하지 않는다.

## 비실적 공시 선택과 무결성 회귀 — 2026-12-05

p.6 정합성은 StructuredInsightService.hasQuarterlyResults의 원문/파싱 해시와 KeywordReadinessService의 종목별 트랜잭션, p.12 장애 검증은 InsightResultSelectionTest·InsightRefreshRunnerTest·EvidenceRetrieverTest에 연결했다. Java 전체205/OpenSearch4, 실패·오류·생략0과 자동화 계약5개 통과다. 비재무 자료 분류는 보수적인 코드 규칙이며 p.13의 실제 Gemini 의미/수치 품질 검증은 별도다. [기능 리뷰](../reviews/pr54-review-fixes-review.md).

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

2026-12-07 p.9~10/12/13 보충: [숫자 생성·진단 리뷰](../reviews/insight-numeric-generation-diagnostics-review.md). 비공개 고정 오류 코드/임의 메시지 차단과 숫자 표시 유지. 단위·전체 검증 및 실제 생성 결과를 구분한다.

2026-12-07 p.9~10/12/13 후속: [공시 유형 숫자 경계](../reviews/source-form-number-context-review.md). 현재 검증된 SEC 유형만 메타데이터로 허용하고 임의 재무 수치는 차단한다. 거부 문장 전체가 아닌 제한 숫자 조각/필드만 비공개 진단한다. 실제 모델 결과는 별도다.

2026-12-07 p.12/13/9~10 후속: [분기·누적 실적 커버리지](../reviews/quarter-ytd-insight-coverage-review.md). 실제 누적 핵심지표 누락·CapEx/현금 혼동 가능성을 보완하고 작업 성공과 공개 품질을 구분한다. 전체 및 실제 모델 결과를 별도로 확인한다.

2026-12-08 뉴스 입력 보충: p.6 원본/기사 버전 분리는 RawNewsCaptureStore/NewsArticle/NewsCaptureMain, p.12 페이지·정정·휴장·수치 경계는 src/test/java/com/fitmeet/daily의 시험에 연결한다. [리뷰](../reviews/alpaca-news-capture-review.md)에 로컬/CI/실자료 상태를 구분한다. DB 생성 작업의 멱등 처리·실제 모델 품질은 이번 캡처 구현에 포함되지 않는다.

## 2026-12-08 뉴스 공개 연결의 적용 근거

p.6 불변 캡처/별도 관측·원본 재검증(DailyStore/VerifiedNewsCapture), p.9~10 고정 실패 코드와 사용 정책 reference, p.12 DailyBriefingFlowTest/DailyHttpIntegrationTest/NewsOpenSearchIntegrationTest, p.13 DailyNumberCatalog/생성 검증/해시 승인으로 연결했다. 실제 MySQL 동시성·증분 checkpoint/영속 색인 job·실제 Gemini 품질/공개 성과는 아직 근거가 아니다. [이번 리뷰](../reviews/daily-news-publication-review.md), [새 명세 대조·후속 계획](../daily/news-ingestion-follow-up-plan.md).

## 2026-12-09 로컬 수집 안정성 추가

p.6/p.12 실제 MySQL8.4의 승인·조회·전체 rollback·동시4개 import를 시험했다. 첫 동시 수집 DuplicateKeyException 재현 뒤 DailyStore의 제한된 새 트랜잭션 재시도를 수정했고 집중3개가 통과했다. p.9~10 HTTP 본문까지의40초/2MB 예산, p.12 로컬 HTTP server7개, p.13 외부 호출 비용을 DB 재시도와 분리했다. 클래스/실패/최종 검사 근거는 [리뷰](../reviews/local-news-ingestion-reliability-review.md). 미구현 checkpoint/job lease·실제 제공자 성공·배포·계정 정지 원인은 증명하지 않는다.

## 2026-12-09 증분 수집·비동기 색인

p.6: NewsRepository의 page/기사/job 원자성·checkpoint CAS/lease fence·최초 관측 보존. p.9~10: provider cooldown, checkpoint/job 대기 및 문서 embedding 예약 지표. p.12: NewsIngestionMySqlTest/NewsSystemIntegrationTest에서 실제 MySQL/OpenSearch의 경쟁/만료 회수·rollback·외부 색인 후 재처리·asOf/권한/해시 경계를 확인한다. p.13: 검증된 chunk/model cache·명시 예산, 기존 숫자/승인 계약 유지. 코드·오류·정확한 결과는 [리뷰](../reviews/incremental-news-indexing-review.md). 원본이 이 특정 구현을 제시했다는 귀속이나 실자료 성능/사업성 증거로 사용하지 않는다.
