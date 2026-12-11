# 뉴스 증분 수집·비동기 색인 후속 계획

2026-12-11: [Daily 연결 리뷰](../reviews/incremental-daily-briefing-review.md). V10에 새 증분 선택 근거/계약/fence를 고정하고 generation hash·승인/공개 재검증에 연결했다. 당일 목표는 실제 Alpaca/Gemini의 수치·등락 근거 초안이며 [로컬 실행](local-actual-news-runbook.md)에서 별도 실제 자료 DB와 검토 보고서를 사용한다. 로컬 검증·실자료·공개는 구분하고 GitHub/Actions/배포 금지는 유지한다.

기준일: 2026-12-08 KST. 사용자 제공 [원본 명세](../references/shockgraph-news-ingestion-architecture-2026-12-08.md)는 그대로 보존한다. 문서의 예시 코드는 구현 지시와 구별하며 현재 소스에 맞춰 아래 순서로 적용한다.

## 현재 기준과 먼저 마무리할 작업

원본의 참고 main은 PR #57이다. 이번 확인의 최신 main은 `3ff69f824a143a381a021ffb928837ca4d1efe62`(PR #61 병합), 열린 PR은 0개였다. 이번 뉴스 공개 연결은 이 main 위의 `feat/daily-news-publication` 작업이다. 기존 V1~V7은 유지하고 현재 작업의 V8은 하루 입력/시세/뉴스 원본/검색 스냅샷/생성/승인 결과를 추가한다. 후속 migration은 병합 직전 최신 번호를 재확인하고 **V9부터** 추가한다. V8이나 SEC 테이블을 소급 변경하지 않는다.

먼저 현재 작업을 로컬→세 저장소 PR/CI→검증 ECR/웹 배포→실제 Alpaca/Gemini/콘텐츠 검토→공개 화면 인수로 마무리한다. 코드·합성 시험·실자료·공개는 각각 판정한다. 새 AWS 역할/고정 명령 적용 전에는 해당 범위 확인을 받는다. 최초 두 기업 공시 인수도 별도로 남겨 두며 뉴스 UI 구현으로 완료 처리하지 않는다.

## 명세와 현재 구현 대조

| 요구사항 | 현재 구현/증거 | 후속 차이 |
|---|---|---|
| Alpaca·공식 캘린더·원본/버전 | AlpacaDataClient/NewsArticle/VerifiedNewsCapture, 원본 재파싱·해시·종목 UUID 검증 | 공급자 공통 NewsProvider/Page 계약·통계 분리 |
| 호출과 DB 트랜잭션 분리 | GitHub 이미지 수집 후 비공개 보관, DailyStore import, 모델 호출은 생성 트랜잭션 밖 | 페이지별 저장과 job 등록을 한 짧은 트랜잭션으로 |
| 증분 수집·누락 복구 | 고정 거래일 범위 전체 캡처·페이지 검증·동일 입력 재사용 | checkpoint/overlap/CAS, 페이지 중간 실패 복구·정기 reconciliation 없음 |
| 수정 기사·최초 관측 | 원문 콘텐츠 해시와 별도 capture observation, 입력별 뉴스 membership | article/version/symbol 정규화, 관측 시점별 수정·철회 정책 |
| 독립 비동기 색인 | 생성 시 뉴스 전용 불변 인덱스를 만들고 검증·벡터 재사용 | 영속 index job/원자적 claim/lease·재시도·회수 없음 |
| BM25/vector/RRF·원본 검증 | OpenSearchEvidenceSearch 공통 엔진, NewsEvidenceStore 출처·시점·해시 검증 | 임의 질문용 읽기 전용 NewsEvidenceSearch와 READY/INDEXING 상태 |
| 실제 가격과 뉴스 설명 | BigDecimal·출처 숫자 렌더링, 가격 관측/가능 해석/보도/부족 구분 | 새 수집/색인 상태를 Daily에도 전달 |
| 승인 결과만 공개 | 해시 확인 승인·읽기 전용 GET·고정 링크·철회·브라우저 사본 | Agent 도구는 이 원본 검증 경계를 재사용하되 전체 Agent는 이번 후속의 비목표 |
| HTTP 장애 제어 | 재사용 HttpClient/고정 호스트/redirect 금지/응답 바이트 상한/실행기 전체 제한 | 본문 별도 deadline·Content-Type·공통 quota/cooldown/Retry-After·jitter 미완료 |
| 실제 DB 경쟁 시험 | 현재 Daily 영속 시험은 H2 MySQL 모드, 실제 OpenSearch 회귀 있음 | 실제 MySQL 8의 unique/rollback/CAS/동시 claim·구 소유자 차단 필수 |

현재의 고정 스냅샷 검색은 과거 요약을 재현하는 데 적합하다. 이를 지속 갱신 뉴스 인덱스라고 부르거나 기존 SEC 인덱스의 쓰기 잠금을 해제하지 않는다.

## 채택·조정 근거

채택: 수집 성공과 검색 가능 상태 분리, DB 작업 테이블, 외부 호출 밖의 트랜잭션, 체크포인트 CAS, at-least-once+멱등 문서 ID, 출처 권한/원본 재검증이다. 모델 장애가 기사 저장을 막지 않고 색인 장애를 재수집으로 해결하지 않게 한다.

조정: Alpaca는 이미 선택했으므로 공급자 재선정을 하지 않는다. 최초 연결은 현재 GitHub Actions→고정 SSM 실행기 하나를 유지한다. 5분 간격은 기본값으로 즉시 켜지 않는다. 데이터 지연·호출 예산·색인 대기량을 측정한 뒤 수집 간격을 결정하며 Spring Scheduler와 동시에 실행하지 않는다. CAMT를 인수 표본으로 먼저 검증하되 기존 SPCX/AVGO/QQQ/SPY 카탈로그와 이번 Daily 연결 범위를 삭제하지 않는다. ETF 커버리지는 실제 결과와 사유로 기록한다.

DB는 기존 MySQL을 사용한다. Redis/Kafka/별도 서비스는 추가하지 않는다. 단일 실행기+DB CAS로 시작하고 다중 실행이 필요하면 DB 소유권/단조 fencing을 구현한다. Watchdog 하나로 exactly-once를 주장하지 않는다. 새 유료 인프라는 이번 후속의 전제가 아니다.

## 단계별 작업과 완료 조건

| 순서 | 변경 경로·내용 | 통과해야 할 검증 |
|---|---|---|
| 0. 계약 확정 | daily/ingestion 패키지 Article/Version/Page/Scope, 공급자 계약표·설정·오류 코드 | 공식 API 경계·수정 정렬·삭제 정책 확인, 사용 설정/실제 계약 근거 구분, 기존 V8 전환 설계 |
| 1. 증분 수집 | NewsProvider/AlpacaNewsProvider/ProviderRateLimiter, CollectionService/PersistenceService/CheckpointRepository, V9 article/version/symbol/checkpoint/index_job | 정상 복수 페이지, 빈 페이지+token, 반복 token/한도/4번째 페이지 실패, 동일 기사·수정·동시 저장, 저장+job 실패 rollback, CAS 실패·구 소유자 쓰기 차단 |
| 2. 영속 색인 | IndexJobRepository/NewsIndexWorker, 뉴스 전용 index/alias·모델/청크 버전, 재사용 어댑터 | 실제 MySQL 동시 claim/lease 회수, embedding 실패 시 기사 유지, bulk item 실패, 색인 후 DB 완료 전 종료→결정적 ID 재처리, 이전 worker 늦은 완료 거부 |
| 3. 읽기 전용 검색 | NewsEvidenceSearch.search(symbol,query,asOf,from,topK), READY/INDEXING/NO_RESULTS/SOURCE_RESTRICTED 상태 | 발행/최초 관측/수정/권한/해시 검증, 미래에 수집한 과거 기사 제외, BM25/vector/RRF 실제 엔진 비교, 기존 SEC/v1/v2/회원·채팅 회귀 |
| 4. Daily·운영 인수 | DailyEvidenceSource의 준비된 뉴스 읽기 연결, 실행 명령/상태/복구 runbook | 모델·검색 실패와 수집 성공 분리, 실제 소량 Alpaca→색인→Gemini→원문 수치·내용 대조, 승인 공개/웹/반복 실행, 비용·지연 기록 |

이는 새 명세 전체를 구현했다는 기록이 아니다. 현재 연결 작업 종료 후 위 순서로 작은 PR을 진행한다. 12/11 공개 목표는 유지하고, 미통과 단계는 실제 인수 조건으로 남긴다.

## 공급자 계약과 HTTP 시험 설계

2026-12-08 확인한 [Alpaca News API](https://docs.alpaca.markets/us/reference/news-3): start/end는 양끝 포함, sort는 updated date, 페이지는 1~50건과 공급자 token, include_content는 가용한 경우다. 내부 `[from,to)`를 공급자에 그대로 가정하지 않는다. 포함 경계 재조회+DB 멱등성을 기본으로 하고 정확히 to인 항목의 다음 구간 처리를 시험한다. 수정 시각 정렬이 수정 시각 필터와 같다고 가정하지 않으며 지연/정정은 정기 backfill로 보완한다. 삭제 피드가 확인되지 않은 상태에서 자동 삭제 감지를 약속하지 않는다.

[공식 뉴스 스키마](https://docs.alpaca.markets/us/docs/streaming-real-time-news)의 id/created_at/updated_at/symbols/source를 보존한다. REST/stream 예시와 실제 응답은 별도로 검증한다. API 접근 가능성이 외부 LLM 전송·임베딩·재표시 권리를 증명하지 않는다. 이미 제공자가 확정된 프로젝트 설정을 유지하면서 실제 계약 근거/보관·정정 의무·예산을 기록하고 미확인 범위를 임의 허용하지 않는다.

HTTP 시험은 mock server의 느린 body·초과 body·잘못된 Content-Type·401/403·429(초/HTTP-date)·503·인터럽트를 재현한다. Clock/sleeper/jitter/transport를 주입하고 최초 호출과 retry 모두 같은 공급자 quota를 소비한다. 수집 checkpoint와 검색 job queue lag, 호출/임베딩/재시도 비용을 별도 관측한다.

## 마이그레이션·운영·복구

V8 승인본과 원본 해시를 유지한다. V9에 새 모델을 추가한 뒤 기존 캡처를 명시적 backfill로 연결하고 건수·버전/해시·종목·시점 동일성을 검사한다. 단방향 전환 전 dual read 진단으로 비교하되 같은 기사 중복 색인을 제품에 반환하지 않는다. 이전 고정 인덱스는 승인본 재현용으로 남긴다. 폐기·권한 철회는 현재 제한을 우선한다.

수집 실패는 checkpoint 유지, 완료된 페이지 유지; index 실패는 저장 뉴스 유지+재시도; FAILED는 운영자 명시 재처리; 코드 롤백은 이전 digest로 복귀하되 새 additive 표는 삭제하지 않는다. 키·기사 전문·서명 URL은 공개 로그/artifact에 남기지 않는다.

개발과 장애 주입·동시성/부하 시험은 격리 로컬 MySQL/Redis/OpenSearch와 CI에서 한다. 현재 API/DB/검색 공유 EC2는 정상 수집·리소스 제한 단일 배치·배포 후 최종 확인에 사용한다. 이것을 완전한 staging 분리라고 부르지 않는다. [AWS 환경 분리 원칙](https://docs.aws.amazon.com/wellarchitected/latest/framework/ops_dev_integ_multi_env.html)과 같은 방향이다.

## 학습 확인 문제

1. 수집: 네 번째 페이지를 실패시켜 앞 페이지는 남고 checkpoint는 유지되도록 시험을 작성한다. 재실행해 job 중복이 없는지 확인한다.
2. 색인: lease가 회수된 이전 token으로 complete를 호출해 실패시키고, 새 소유자가 같은 문서 ID로 완료하게 한다.
3. 검색: 발행 시각은 과거지만 최초 관측 시각이 asOf 이후인 기사를 넣고 과거 검색에서 제외되는 이유를 설명한다.

클래스별 호출 흐름: 외부 실행기→소유권→수집(HTTP)→페이지 저장+job(짧은 TX)→checkpoint CAS(TX), 별도 worker→claim(TX)→청크/임베딩/색인(외부 호출)→조건부 완료(TX), 조회→검색 후보→DB 원본/시점/권한 검증이다.

## 2026-12-09 로컬 진행 보충
GitHub 접근 문제와 무관하게 로컬에서 계속한다. HTTP body 전체 deadline/미디어·크기/취소 및 실제 MySQL8.4 import 경쟁·rollback 시험부터 구현했고 집중 HTTP7/MySQL3개가 통과했다. 전체 로컬 결과·실제 제공자 인수는 별도다. checkpoint/CAS/영속 index job의 전체 Phase1·2 완료가 아니다. 코드/오류/판정: ../reviews/local-news-ingestion-reliability-review.md.

## 2026-12-09 증분·색인 구현 보충
V9와 NewsCollectionService/Repository/IndexWorker/SearchIndex/EvidenceSearch, one-shot Operator를 로컬 구현했다. 기사+job TX·checkpoint CAS·독립 lease/재시도·원본 재검증을 집중 시험으로 확인했고 전체 회귀와 WSL prod 프로필 인수는 기능 리뷰에 별도 기록한다. 원격 최신 상태는 사용자 금지로 조회하지 않았다. 기존 V8 생성 입력의 고정/공개는 유지하며 새 검색 도구를 Daily 자동 입력으로 승격하는 연결·실제 공급자/모델·외부 예약·공개 인수는 남는다. 구현/오류/검증 근거: ../reviews/incremental-news-indexing-review.md.
