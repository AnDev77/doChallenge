# 증분 뉴스 수집·비동기 색인 실행과 복구

2026-12-09 KST. 현재는 사용자 지시에 따라 로컬 실행/검증/commit만 한다. GitHub·Actions·AWS 배포는 하지 않는다. 기존 SEC와 V8 고정 요약은 유지한다.

## 기본 흐름

수집은 원본 page→기사/버전/종목→PENDING job을 한 짧은 MySQL TX에 저장한다. 전체 page 완료 후에만 checkpoint upper를 CAS로 전진한다. 별도 worker는 claim(TX)→임베딩/뉴스 색인(TX밖)→소유권 확인 완료(TX)다. 수집 성공과 검색 준비 상태는 다르다. 수집에 모델 키가 필수는 아니며 임베딩 실패가 기사 원본을 삭제하지 않는다.

실행기는 Java의 일회성 `NewsPipelineOperator`다. `--spring.main.web-application-type=none --app.news.enabled=true --app.news.operator.action=...`가 모두 필요하다. 기본은 비활성, 자동 scheduler는 없다. 동시에 기존 Daily/Insight operator를 켜면 거부한다. 실제 provider 호출은 별도로 준비한 로컬 비밀 환경 파일을 사용할 때만 실행하며 키를 소스/명령 인수/로그에 적지 않는다. 이번 인수는 비밀값 없는 fixture로 실행한다.

| action | 의미 | 주요 설정 |
|---|---|---|
| collect | 설정 종목의 checkpoint-overlap부터 고정 상한까지 수집 | app.news.symbols=CAMT, 최초 lookback, delay |
| reconcile | 늦은 기사/정정의 명시 기간 재수집, checkpoint 유지 | app.news.from/to UTC, 구간8일 이하 |
| index | 준비된 job을 제한된 수만큼 처리 | app.briefing.search.endpoint, Gemini키/허용설정, 예산 |
| status | 상태별 job수/최고 대기/수집 upper·lag·실패/일일 embedding호출 조회 | 모델·검색 호출 없음 |
| requeue | FAILED만 운영자 명시 재처리 | app.news.job-id; fence/누적 비용은 유지 |
| restrict | 해당 기사 근거의 현재 사용 차단 | app.news.article-id; 재수집으로 자동 해제되지 않음 |

공급원은 Alpaca로 고정됐고 `ALPACA_API_KEY_ID`, `ALPACA_API_SECRET_KEY`와 paper/live 선택을 사용한다. 원본 저장·임베딩/공개 각각의 `app.daily.alpaca.contract-reference/allowed-*` 사용 설정을 재사용한다. API 접근이 허용 범위의 증명이 되는 것은 아니다. 기존 source reference가 바뀌면 이전 기사 자료를 자동으로 재승인하지 않는다.

## 설정과 초기 예산

Duration은 ISO-8601(`PT30M`, `P1D`)이다.

| app.news 설정 | 기본 / 제한 |
|---|---|
| enabled | false; 명시적으로 켠 nonweb operator만 실행 |
| symbols | CAMT; 현재5종목 catalog를 지원하며 설정으로 선택 |
| initial-lookback / overlap / delay | P1D / PT30M / PT15M |
| collection-deadline / collection-lease | PT2M / PT5M; lease는deadline+20초 이상 |
| max-pages / request-spacing-ms | 100 / 1000ms; 모든 retry도 같은 quota |
| index-deadline / index-lease | PT10M / PT5M; 실행deadline 최대15분 |
| max-index-jobs / max-index-attempts | 5 / 4 |
| embedding-budget | 작업 및 모델계약별 UTC 일일600회; reserve를DB에서선행 |

응답2MB/page·수집20MB·page100·원문chunk200/기사 상한은 초과 시 명시 실패다. 원문을 잘라서 완료로 표시하지 않는다. 검색 DB scope5000 초과도 명시 실패다. 실제 계정의 rate limit/지연·비용을 측정한 뒤 수치를 조정한다. API의 날짜 정렬만으로 모든 수정/삭제를 실시간 탐지한다고 주장하지 않는다.

## 로컬 전체·운영 프로필 검증

WSL Ubuntu에서 저장소 루트 기준:

```sh
bash deploy/local/verify.sh
bash deploy/local/verify-news-production.sh
```

첫 명령은 Java 전체/실제 MySQL/기존 검색/뉴스 통합 시험·JAR·Docker를 검증한다. 두 번째는 **별도 로컬 DB** `shockgraph_news_acceptance`, Redis, OpenSearch, 같은 이미지의 `prod` 프로필을 기동한다. loopback 포트13316/16379/19210/18080을 사용하고 로컬 전용 임의 비밀번호를 build/news-production.env(600)에 만든다. 운영 비밀값을 읽지 않는다. 제품 클래스는 이미지 JAR에서 로드하며 시험용 진입점/자료 두 종류만 추가 mount한다. 합성 provider·3차원 벡터로 checkpoint→job→실제 색인→BM25/vector/RRF→공개 비노출/HTTP권한/CORS를 확인한다. 실제 Alpaca/Gemini나 AWS 환경 성공이 아니다.

로그는 build/local-validation.log와 build/news-production-validation.log, JUnit은 build/reports/tests의 test/mysqlTest/opensearchTest/newsSystemTest다. 다음 명령은 상태만 읽는다.

```sh
docker compose -p shockgraph-news-prod-local --env-file build/news-production.env -f deploy/local/news-production.yaml ps
docker stats --no-stream
```

환경 파일을 출력하거나 `compose config`의 확장된 비밀값을 로그에 남기지 않는다. 같은 프로젝트를 다시 실행할 때 같은 환경 파일을 재사용한다. 볼륨을 지우는 명령을 기본 복구로 쓰지 않는다.

## 장애 복구·버전 경계

- 수집 중단: checkpoint 유지, 커밋한 page/기사/job 유지. 같은 구간을 다시 읽어 멱등 upsert한다. 429가 요구한 재개 시각 전에는 수집기를 실행하지 않는다.
- lease 만료: 새로운 소유자가 회수한다. 이전 소유자의 DB 완료/실패와 외부 OpenSearch 낮은 fence 쓰기를 거부한다.
- 임베딩/색인 실패: 원본은 유지한다. RETRY_WAIT는 next_attempt_at 뒤 claim, FAILED는 원인 확인 후 requeue다. 외부 색인 후 DB 완료 전 종료는 같은 doc ID와 검증한 cache로 복구한다.
- 권한/원문/계약 불일치: 검색 근거 반환을 차단한다. 현재 제한은 과거 asOf보다 우선한다. 새 미준비 버전이 있으면 과거 버전으로 몰래 대체하지 않는다.
- 모델·차원·청크 변경: 다른 계약 hash/뉴스 index다. 새 계약 job은 재수집/reconcile로 등록하고 기존 결과를 성공 상태로 재사용하지 않는다. 이전 SEC/Daily 동결 색인은 변경하지 않는다.

V8 Daily 공개 결과와 새 뉴스 검색 도구를 자동 연결하는 후속에서는 선택 버전 집합을 고정 입력 hash에 포함해야 한다. 현재 브라우저 GET에서 외부 수집/모델을 호출하거나 새 비공개 기사를 즉시 공개하지 않는다.

상태 확인 전 컨테이너가 종료돼 있으면 같은 WSL 세션에서 위 프로젝트의 compose up -d --no-build --wait를 먼저 실행한다. 실제 status 명령은 준비 상태 확인 후 정상 종료를 검증했다. worker 실행의 종료0과 개별 job의 SUCCEEDED는 별개이므로 status/출력 상태를 함께 확인한다. 임베딩 예산/지표는 색인용 문서 호출 예약이며 Agent의 조회별 query 호출 정책은 별도 후속이다.
