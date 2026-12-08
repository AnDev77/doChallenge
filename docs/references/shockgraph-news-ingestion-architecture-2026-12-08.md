# ShockGraph — 뉴스 수집 및 검색 색인 파이프라인 개선 명세

- 작성일: 2026-12-08 (KST)
- 대상: `AnDev77/doChallenge` Java/Spring Boot 백엔드
- 목적: Codex 구현 지시 및 검증 기준
- 참고 기준: 학습 중 확인한 main `bfc950957768821e4ea7ccd9e99ef56db4ba63e6` (PR #57, 2026-12-07). 이 문서를 작성하면서 최신 코드를 다시 조회하거나 변경하지 않았다. 구현 전에 최신 main을 확인한다.

## 1. 목표와 범위

공시 중심 RAG를 뉴스까지 확장하여 Daily Intelligence 및 사용자 질문 기반 AI Research Agent에 신뢰할 수 있는 최신 근거를 제공한다. 공시가 없는 거래일에도 뉴스 검색과 분석이 가능하도록 한다.

핵심 원칙:

1. 외부 API 호출과 DB 트랜잭션을 분리한다.
2. 재수집과 재실행은 허용하되 데이터 누락 및 중복 저장을 최소화하고 검증 가능한 일관성을 보장한다.
3. 뉴스 수집과 AI 임베딩·검색 색인을 독립된 작업으로 분리한다.
4. 출처, 발행 시각, 수집 시각, 콘텐츠 버전을 유지한다. 근거가 없으면 추정하거나 생성하지 않는다.
5. 기존 공시 수집, OpenSearch 검색, 브리핑 승인 및 공개 API 계약을 유지한다.

**MVP:** 단일 뉴스 공급자, 소수 종목(CAMT 우선; QQQ/SPY 확대는 공급자의 커버리지 확인 후), 주기적 증분 수집, DB 작업 테이블 기반 비동기 색인, 읽기 전용 뉴스 검색 서비스. 종목별 수집 범위는 설정으로 관리한다.

**비목표:** 예측 모델 및 MLOps, Kafka 브로커 신규 운영, 다중 공급자 자동 전환, 뉴스만으로 주가 변동 원인 단정, 사용자 투자 가설 및 Agent 전체 구현, 자동 투자 추천. 향후 확장 지점만 마련한다.

## 2. 기존 코드 확인 (구현 전 필수)

최신 main, 열린 PR 및 `Review.md`를 확인한 뒤 기존 모듈·라이브러리·마이그레이션 번호를 조사한다. 다음 경로는 학습 당시 확인된 참고 대상이며 현재 구조에 맞춰 조정한다.

- `src/main/java/com/fitmeet/briefing/ingestion/SecClient.java`: HttpClient 재사용, 응답 상태/미디어 유형/크기 검증
- `.../ingestion/FilingIngestionService.java`: 외부 통신, 청크 처리, 원문 저장, DB 저장 오케스트레이션
- `.../ingestion/SecIngestionRunner.java`: 설정 기반 일회성 실행
- `.../ingestion/FilingDocumentRepository.java`: 원문 버전·청크 저장
- `.../retrieval/` 및 `.../retrieval/opensearch/`: 시점 격리, 근거 검증, 임베딩 및 Hybrid Search 구현
- `docs/current-product-direction.md`, `docs/briefing/structured-insight-runbook.md`, `deploy/local/verify.sh` 및 CI 설정

기존 공시의 고정 스냅샷 색인과 지속 갱신형 뉴스 색인의 요구사항은 다르다. 기존 공시 인덱스를 임의로 수정하거나 쓰기 잠금을 해제하지 않는다. 공통 추상화는 실제 중복과 계약을 확인한 후 적용한다.

## 3. 목표 아키텍처

```mermaid
flowchart TD
    S[NewsScheduler] --> L[수집 작업 소유권 / lease]
    L --> I[NewsIngestionService]
    C[(MySQL Checkpoint)] --> I
    I --> P[NewsProvider Interface]
    P --> A[Provider Client / Adapter]
    A --> R[공급자 공통 Rate Limiter / Retry]
    R --> N[외부 News API]
    N --> R --> A --> P --> I
    I --> V[정규화 / 페이지 검증]
    V --> T[짧은 DB 트랜잭션]
    T --> D[(뉴스 원문 및 버전)]
    T --> J[(영속 Index Job)]
    I -->|전체 페이지 커밋 성공 후 CAS| C
    J --> W[NewsIndexWorker]
    W --> E[Chunking / Embedding]
    E --> O[(OpenSearch 뉴스 인덱스)]
    W -->|완료 / 재시도 / 실패 기록| J
    O --> Q[NewsEvidenceSearch]
    D -->|원본 버전 및 권한 재검증| Q
    Q --> G[향후 AI Research Agent / Daily Intelligence]
```

수집 완료와 검색 가능 상태를 별도로 관리한다. 뉴스가 DB에 저장됐다고 즉시 OpenSearch 검색 가능하다고 간주하지 않는다.

## 4. 책임 분리 및 인터페이스

| 컴포넌트 | 책임 |
|---|---|
| NewsScheduler / 외부 실행기 | 주기적 실행 및 종료 제어 |
| CollectionLeaseService | 작업 소유권 획득·갱신·해제 |
| NewsIngestionService | checkpoint, overlap, 수집 범위, 페이지 순회, 성공 판단 |
| NewsProvider | 공급자별 API 호출을 숨기는 공통 계약 |
| ProviderNewsClient | HTTP 통신, 인증, 응답 검증, 공급자 DTO → 공통 모델 |
| ProviderRateLimiter | 공급자·요청 한도 공유 범위별 호출 제한 및 cooldown |
| NewsPersistenceService | 페이지 단위 뉴스 및 색인 작업 원자적 저장 |
| NewsRepository | 뉴스 식별·버전·종목 연결 영속화 |
| CheckpointRepository | 조회 구간 상한 조건부 갱신 |
| IndexJobService | 작업 claim, lease, 재시도, 완료 및 장애 복구 |
| NewsIndexWorker | 트랜잭션 밖에서 임베딩 및 색인 수행 |
| NewsEvidenceSearch | 검색 후보 및 원본 검증, 출처·시점 조건 반환 |

```java
public interface NewsProvider {
    NewsPage fetch(String symbol, Instant from, Instant to, String cursor)
        throws IOException, InterruptedException;
}

public record NewsPage(List<NewsArticle> articles, String nextCursor) {}
```

예시 인터페이스이며 공급자의 실제 pagination 및 조회 시점 계약을 확인하고 수정한다. 내부 `NewsArticle`에는 provider, externalArticleId, publisher, canonicalUrl, title, 허용된 본문/요약, publishedAt, providerUpdatedAt(있는 경우), fetchedAt, symbol 관련 정보 등을 포함한다. 공급자 자체의 ID를 추측하지 않는다.

## 5. 데이터 공급자 및 이용권 게이트

공급자 선택 전 공식 문서/요금제/계약에서 다음을 확인하고 근거 링크 및 확인일을 Review.md에 기록한다.

- 종목 검색, 페이지 토큰, 시간 범위, 정렬, 과거 데이터 및 수정 기사 지원
- 요청 한도 적용 범위(API 키, 계정, endpoint 등), 429 및 Retry-After 정책
- 데이터의 서버 저장, 임베딩, 외부 LLM 전송, 파생 요약, 원문 인용, 상업 서비스 재표시 권한
- 보관 기간, 삭제/정정 의무, 비용 및 운영 예산

확인되지 않은 권한을 허용된 것으로 간주하지 않는다. 전문 저장이 불가하면 허용된 제목·메타데이터·링크만 처리하고 AI 전송/색인도 권한 범위 내에서 수행한다. 실 API 계약이 미확정이면 FakeNewsProvider 및 fixture로 개발·테스트한다. 가상 뉴스는 운영에 공개하지 않는다.

## 6. HTTP 통신과 장애 제어

- HttpClient는 Spring Bean 또는 공급자 client의 재사용 가능한 인스턴스로 관리한다. 요청마다 생성하지 않는다.
- 연결 제한(예: 5초), 요청 제한(예: 15초), 본문 읽기 제한, 응답 크기 제한, 전체 작업 deadline을 각각 검토한다. 숫자는 초기 예시이며 공급자 SLO에 맞춰 설정한다.
- Java 21 `BodyHandlers.ofInputStream()`은 본문 전체를 읽기 전에 반환할 수 있다. `HttpRequest.timeout()`만으로 전체 본문 시간을 제한한다고 가정하지 않는다. 제한된 body subscriber/검증된 클라이언트 등의 방식을 선택하고 느린 본문을 테스트한다.
- JSON schema/필수 필드/Content-Type/문자 인코딩 검증, 스트림 닫기, 민감 정보 로그 마스킹을 적용한다. 임의 URL 및 redirect는 허용 목록으로 제한한다.
- Rate Limiter는 모든 최초 호출과 retry에 적용한다. 동일 한도를 공유하는 여러 종목·서버는 공통 예산을 사용한다. 다중 인스턴스에서는 분산 한도 또는 단일 수집 실행기로 제어한다.

| 응답/장애 | 처리 |
|---|---|
| 2xx 및 정상 계약 | 파싱·검증 후 반환 (빈 기사 목록의 의미는 공급자 계약 준수) |
| 400/401/403/일반 404 | 기본 재시도 금지, 설정/요청 오류 기록 |
| 429 | Retry-After(초 또는 HTTP-date) 준수, 동일 한도 범위의 요청 cooldown |
| 일시적 5xx/네트워크 장애 | 제한적 exponential backoff + jitter |
| 스키마 불일치/허용 크기 초과 | 실패 기록, checkpoint 전진 금지 |
| 인터럽트/종료 요청 | 중단 및 interrupt 상태 보존, 무조건 재시도 금지 |

재시도 3회라면 최초 요청을 포함해 최대 4회다. 예시 backoff: 1, 2, 4초, 개별 상한 30초. Full jitter를 적용하더라도 Retry-After보다 일찍 재요청하지 않는다. 서버 요구 대기 시간이 전체 deadline보다 길면 작업을 종료하고 재실행 가능 시각을 기록한다. 무한 재시도 금지. 공급자 전체 장애는 종목별 실패와 구분하여 요청 폭주를 막는다.

## 7. Scheduler, lease 및 동시성

초기 기본안은 단일 실행기에서 5분 fixedDelay로 실행하는 방식이다(설정값, 실제 공급자 한도에 맞춰 조정). 기존 SSM/일회성 Runner 운영 구조가 적합하다면 이를 우선 재사용하며 두 스케줄러를 동시에 활성화하지 않는다. 실제 필요성 없이 Redis 락을 새로 도입하지 않는다.

다중 인스턴스 또는 Blue/Green 동시 가동 시에는 공급자·종목 또는 수집 범위 단위의 소유권을 보장한다. Redis lease를 선택하는 경우:

- `SET key unique-token NX PX ttl`로 획득, 작업 동안 소유권 일치 조건으로 원자적 TTL 갱신(Watchdog).
- 해제 시 소유권 확인과 삭제를 원자적으로 수행. 단순 DEL 금지.
- GC pause/네트워크 단절/Redis 장애 등으로 lease 상실 가능. 갱신 실패 시 추가 호출과 checkpoint 전진을 중단한다.
- DB unique key, checkpoint CAS, 필요한 경우 단조 증가 fencing token으로 늦게 돌아온 구 소유자의 쓰기를 차단한다. Watchdog만으로 정확히 한 번 실행을 보장한다고 주장하지 않는다.
- 전체 작업 deadline을 설정하고 예외·종료 시 작업 상태를 기록한다.

## 8. Pagination과 증분 수집

- checkpoint key: 공급자 + 수집 scope(종목/쿼리). 공급자 계약 변경 시 scope/version도 분리한다.
- `last_success_upper_bound`: 모든 페이지 저장을 완료한 조회 구간의 상한. 단순 작업 종료 시각이나 마지막 기사 발행 시각이 아니다.
- 시작 시각 `from = checkpoint - overlap`, 상한 `to = clock.instant()`을 한 번 고정한다. 최초 수집 lookback 및 overlap은 설정으로 제한한다(초기 예시 30분).
- 시간 범위는 가능하면 `[from, to)`로 정의한다. 공급자의 inclusive/exclusive 규칙에 맞춰 변환하고 경계값을 테스트한다.
- 공급자의 cursor를 그대로 사용. 반복 토큰, 페이지 수 상한, deadline 초과, 잘린 응답, 잘못된 페이지를 검출한다. 기사 목록이 비어 있더라도 다음 토큰이 있다면 계약에 따라 계속 진행한다.
- cursor를 지원하지 않는 공급자는 안정적인 정렬과 고정 시간 범위 및 overlap/reconciliation을 이용한다. offset 방식만으로 누락 없음을 보장하지 않는다.
- 전체 페이지의 뉴스 및 index job 커밋 성공 후 checkpoint를 CAS로 갱신한다. 실패 시 기존 상한 유지, 재실행 시 중복 조회 허용.
- 발행 시각보다 공급자 등록/수정 시각 기반 증분 조회가 가능하면 우선 고려한다. 늦게 등록된 기사와 수정·삭제의 복구를 위해 주기적 backfill/reconciliation을 설계한다. overlap은 임의의 지연을 모두 해결하지 못한다.

예: checkpoint 09:00, to 10:00, overlap 30분 → 조회 08:30~10:00. 4/5 페이지에서 실패하면 checkpoint 09:00 유지. 다음 수집에서 저장된 기사는 멱등 처리하며 누락 페이지도 다시 조회한다.

## 9. DB 설계 및 트랜잭션 경계

기존 DB 스타일(jOOQ/Flyway 등 최신 저장소 확인)에 맞춰 신규 migration을 작성한다. 아래는 논리 모델이며 정확한 DDL은 기존 스키마를 확인 후 확정한다.

| 테이블 | 주요 필드 / 제약 |
|---|---|
| news_article | id, provider, external_article_id, publisher, canonical_url; UNIQUE(provider, external_article_id), key NOT NULL |
| news_article_version | id, article_id FK, content_hash, title, permitted_text, published_at, provider_updated_at, fetched_at, source metadata, parser_version, rights/status; UNIQUE(article_id, content_hash, 필요한 버전 식별 필드) |
| news_article_symbol | article_id, symbol; UNIQUE(article_id, symbol) |
| news_collection_checkpoint | provider, scope, last_success_upper_bound, revision; 복합 PK 또는 UNIQUE |
| news_index_job | id, version_id, index/model/chunk_version, state, attempt, next_attempt_at, lease_token, lease_until, last_error; UNIQUE(version_id, index/model/chunk_version) |

ID가 없는 공급자는 안정적인 식별 정책과 충돌 위험을 별도로 정의한다. 동일 공급자 ID의 반복 수집과 여러 공급자의 동일 기사 판단은 다른 문제다. 원본 버전 보존 정책 및 내용 해시의 대상 필드/정규화 규칙을 명시하고, 내용이 변한 경우 새 버전을 저장한다. 재수집은 최초 관측 시각을 덮어쓰지 않는다. 종목 연결은 기사 내용 버전과 별도로 멱등 갱신한다.

### 트랜잭션 정책

1. 외부 HTTP 및 파싱: DB 트랜잭션 밖.
2. 페이지 저장: 짧은 트랜잭션에서 기사, 버전, 종목 연결, 영속 index job을 함께 커밋. 저장과 job 등록 중 하나라도 실패하면 모두 롤백.
3. 수집 전체 완료: 별도의 짧은 트랜잭션에서 checkpoint CAS(`revision` 또는 기존 상한과 비교 + 단조 증가) 수행.
4. job claim / 상태 갱신: 각각 짧은 트랜잭션.
5. 임베딩 및 OpenSearch 호출: DB 트랜잭션 밖.

Spring proxy self-invocation을 피하도록 페이지 저장을 별도 Bean으로 구성하거나 TransactionTemplate 사용. Checked exception 발생 시 rollback 계약도 명시한다. DB 트랜잭션으로 HTTP/LLM 호출 비용이 롤백되지 않는다는 점을 전제로 설계한다.

## 10. 수집 서비스 구현 예시

아래 코드는 이전 학습에서 논의한 구조를 보완한 의사 코드다. 클래스명, 반환형, 예외, 설정, lease 및 트랜잭션 구현은 기존 코드에 맞춰 작성한다. 그대로 복사해 컴파일 가능한 완성 코드라고 간주하지 않는다.

```java
public void collect(CollectionScope scope, CollectionLease lease)
        throws IOException, InterruptedException {
    Checkpoint previous = checkpoints.loadOrInitialize(scope);
    Instant from = previous.upperBound().minus(overlap);
    Instant to = clock.instant();
    if (!to.isAfter(previous.upperBound())) return;

    String cursor = null;
    Set<String> visited = new HashSet<>();
    int pages = 0;
    do {
        lease.requireOwnership();
        deadline.requireRemaining();
        if (++pages > maxPages) throw new IllegalStateException("Page limit");

        // HTTP, retries and parsing are outside a DB transaction.
        NewsPage page = provider.fetch(scope.symbol(), from, to, cursor);
        validator.validate(page, scope, from, to);
        lease.requireOwnership();

        // Separate bean: returns only after the DB transaction commits.
        persistence.savePage(scope, page.articles());

        cursor = page.nextCursor();
        if (cursor != null && !visited.add(cursor)) {
            throw new IllegalStateException("Repeated cursor");
        }
    } while (cursor != null);

    lease.requireOwnership();
    // CAS and any required fencing must be enforced in DB, not just checked above.
    if (!checkpoints.advance(scope, previous.revision(), to, lease.fence())) {
        throw new IllegalStateException("Checkpoint ownership/version changed");
    }
}
```

```java
@Transactional
public void savePage(CollectionScope scope, List<NewsArticle> articles) {
    for (NewsArticle article : articles) {
        var stored = repository.saveIdempotently(article);
        repository.linkSymbolIfAbsent(stored.articleId(), scope.symbol());
        // Ensure durable work exists even if this is an already known version.
        jobs.enqueueIfAbsent(stored.versionId(), indexVersion, modelVersion, chunkVersion);
    }
}
```

`enqueueIfAbsent`는 기존 성공 작업을 다시 PENDING으로 바꾸지 않는다. 유효한 데이터 삭제/재색인 시에는 명시적 정책과 별도 작업 키를 사용한다. 체크포인트 초기화와 페이지 저장은 DB에서 동시 실행에 안전해야 한다. lease 확인과 외부 쓰기 사이에는 경쟁 조건이 남으므로 DB CAS/fencing 및 멱등 키를 실제로 구현한다.

## 11. 비동기 색인 작업과 장애 복구

초기에는 MySQL 영속 작업 테이블을 사용한다. 인메모리 큐나 `@Async`만으로 작업의 유실 방지를 보장하지 않는다. 작업 테이블은 기사 저장과 함께 커밋하며, 워커는 별도로 실행한다.

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> RUNNING: 원자적 claim + lease
    RUNNING --> SUCCEEDED: 색인 확인 + 소유권 조건부 완료
    RUNNING --> RETRY_WAIT: 일시적 실패
    RUNNING --> RETRY_WAIT: lease 만료 및 회수
    RETRY_WAIT --> RUNNING: 재시도 시각 도달 후 claim
    RUNNING --> FAILED: 영구 실패 또는 한도 초과
    FAILED --> PENDING: 운영자 명시적 재처리
```

- 작업 claim은 MySQL 트랜잭션 내 조건부 UPDATE 또는 `SELECT ... FOR UPDATE SKIP LOCKED` 등의 적합한 방법을 사용한다. 현재 MySQL 버전과 인덱스를 확인한다.
- `RUNNING`에는 고유 attempt/lease token과 만료 시각을 기록한다. 완료/실패/연장 갱신은 해당 소유자와 상태가 일치할 때만 수행한다.
- lease가 만료된 작업은 회수 가능해야 한다. 중단된 이전 워커의 늦은 완료가 새 소유자의 결과를 덮어쓰지 않게 한다.
- 임베딩 결과는 원문/청크 해시와 모델·차원·전처리 버전이 모두 일치할 때만 재사용한다. 기존 검증된 임베딩 재사용 코드가 적용 가능한지 확인한다.
- OpenSearch 문서 ID는 불변 원문 버전 ID, chunk ordinal/해시 및 색인 계약을 기반으로 결정적으로 생성한다. 동일 작업 재실행은 같은 문서에 반영한다. 모델/콘텐츠 변경은 새로운 버전으로 관리한다.
- bulk 색인은 HTTP 200만으로 성공 처리하지 않는다. 개별 item 오류 및 필요한 모든 chunk의 성공 여부를 확인한다.
- DB 완료 기록 전에 프로세스가 종료될 수 있다. at-least-once 처리와 멱등 색인으로 복구하며 exactly-once 외부 호출을 약속하지 않는다. 임베딩 중복 비용도 별도로 추적한다.
- 실패한 작업에는 제한된 retry 및 next_attempt_at을 적용한다. 영구 실패는 FAILED 상태로 남겨 운영자가 조사할 수 있어야 한다.

```java
public void processOne() {
    var claimed = jobs.claimNext(); // short transaction
    if (claimed.isEmpty()) return;
    var job = claimed.get();
    try {
        // No DB transaction spanning model or search HTTP calls.
        var evidence = versions.loadAndVerify(job.versionId());
        var chunks = chunker.split(evidence);
        var vectors = embeddings.embedOrReuse(chunks, job.modelVersion());
        index.upsertAndVerify(job, chunks, vectors); // deterministic IDs
        jobs.completeIfOwned(job.id(), job.leaseToken());
    } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        jobs.releaseOrRecoverByLease(job.id(), job.leaseToken());
    } catch (Exception e) {
        jobs.failOrRetryIfOwned(job.id(), job.leaseToken(), classify(e));
    }
}
```

색인 성공과 DB 완료는 하나의 분산 트랜잭션이 아니다. 검색 조회에서 READY 여부와 원본 버전을 재검증하여 불완전/폐기/권한 철회 문서를 노출하지 않는다. Kafka 도입은 처리량, 작업 대기 시간 및 독립 소비자의 필요가 확인된 후 검토하며 그때 Transactional Outbox를 설계한다.

## 12. OpenSearch 및 AI Agent 연계

뉴스 전용 색인/alias를 기존 공시 색인과 분리하고 매핑·임베딩 차원·모델 버전을 명시한다. 외부 ID, 내부 article/version/chunk ID, symbol, published_at, fetched_at, content_hash, source_url, rights/status, text 등을 검색·검증에 사용할 수 있어야 한다. 기존 검색 엔진과 호환되는 계약으로 구현한다.

- 발행 시각과 최초 관측(수집) 시각을 분리한다. UTC 저장, 화면에서 사용자 시간대로 변환한다.
- as-of 검색 시 적어도 `published_at <= asOf`, `fetched_at <= asOf`를 만족하는 버전만 후보로 사용한다. 버전 선택은 그 시점까지 관측된 수정/철회 상태를 반영한다. 이전 원문을 새 버전으로 덮어쓰지 않는다. 권한 삭제 등 현재 준수해야 할 제한은 과거 조회보다 우선한다.
- 키워드/BM25, 벡터, RRF 기반 hybrid 검색은 기존 구현을 검토하여 적용한다. 종목, 시간 구간, 권한 범위 필터를 적용한다.
- OpenSearch는 검색 후보를 위한 색인이다. MySQL 또는 검증된 원문 저장소의 버전/해시/권한/상태를 재확인한 근거만 반환한다.
- `NewsEvidenceSearch.search(symbol, query, asOf, from, topK)`는 읽기 전용 내부 서비스로 제공한다. 향후 `searchNews` Tool에 연결할 수 있도록 결과 구조를 정의한다. 지금 단계에서 Agent 전체를 구현하지 않는다.
- 반환 예시: article_id, version_id, chunk_id, publisher, title, source_url, published_at, fetched_at, permitted_excerpt, content_hash. 검색 결과가 없거나 색인이 지연됐을 때 그 상태를 명시한다.
- 기사 본문과 외부 응답은 신뢰할 수 없는 데이터다. 프롬프트 내 명령으로 실행하지 않는다. 원문 확인이 불가능하거나 이용권이 없는 근거를 만들어내지 않는다.
- 시세 움직임과 뉴스 발행이 시간상 가까워도 인과관계라고 단정하지 않는다.

## 13. 설정 및 운영 관측

기존 설정 규칙에 맞춰 외부화하고 테스트 가능한 Clock, retry sleep, random, provider client를 주입한다. 실제 키는 Secret/환경 변수로만 관리하며 문서, 소스, 로그에 저장하지 않는다.

| 설정 예시 | 초기 제안 / 주의 |
|---|---|
| news.enabled | 기본 false, 명시적으로 활성화 |
| news.symbols | CAMT부터, 범위는 설정 가능 |
| news.interval | 5분 fixedDelay 또는 기존 외부 실행기 주기 |
| news.overlap | 30분, 공급자 지연 분포에 맞춰 조정 |
| news.initial-lookback | 비용/권한 확인 후 결정 |
| news.max-pages | 작업 상한 예: 100, 초과 시 실패 (완료 처리 금지) |
| news.connect-timeout / request-timeout | 예: 5초 / 15초 |
| news.body-limit / body-deadline | 응답 계약에 맞춰 제한 |
| news.max-retries | 예: 3회, 총 시도 4회 |
| news.job-deadline / lease | 최대 작업 시간, 갱신 주기, 회수 정책을 함께 설정 |
| news.provider-quota | 공급자 공식 계약에 맞춰 지정 |
| news.embedding-budget | 일별/작업별 호출량·비용 제한 |

관측 항목: 공급자별 호출량/429/5xx/timeout, 페이지 수, 신규·중복·수정 기사 수, 수집 성공률, checkpoint 지연, published-to-fetched 지연, 색인 대기량/최고 대기 시간, 실패/재시도/lease 회수 횟수, 임베딩 호출량 및 추정 비용. 로그에 run_id, scope, job_id, 오류 분류를 남기되 API 키, 불필요한 원문 전문 등은 남기지 않는다. 임베딩 지연과 수집 지연을 구분하여 운영한다.

## 14. 테스트 및 완료 기준

외부 공급자 호출은 기본적으로 mock HTTP server/fixture로 검증한다. 시간 의존성은 고정 Clock과 주입 가능한 backoff를 사용하여 테스트한다. 실제 공급자/LLM 운영 키가 없는 테스트가 실행 가능해야 한다.

| 검증 시나리오 | 기대 결과 |
|---|---|
| 정상 응답·복수 페이지 | 모든 페이지 저장 후에만 checkpoint 전진 |
| 4번째 페이지 timeout | 1~3페이지 커밋 유지, checkpoint 유지, 재수집 복구 |
| 동일 기사 반복 및 두 수집기 동시 실행 | 동일 버전 중복 없음, job 중복 없음 |
| 같은 기사 수정 | 새 버전, 이전 버전과 최초 관측 시각 유지 |
| 늦게 등록된 기사 | overlap 내 재수집 및 중복 제거 |
| 날짜 경계·동일 timestamp | 공급자 계약에 따른 누락 없는 경계 처리 검증 |
| 반복 cursor / 페이지 상한 초과 | 무한 반복 없이 실패, checkpoint 유지 |
| 빈 페이지 + next token | 공급자 계약대로 계속 수집 |
| HTTP 401/403 | 불필요한 재시도 없음 |
| HTTP 429 Retry-After | 같은 quota scope 요청 제한, 지시 시각 이전 재호출 금지 |
| HTTP 503 / 일시적 timeout | 횟수·deadline 내 재시도 |
| 느린 본문 / 과대 응답 | 읽기 제한 또는 작업 deadline에 의해 종료, 크기 제한 준수 |
| 인터럽트 | 중단, interrupt 상태 보존, 후속 요청 금지 |
| lease 만료/회수 후 구 소유자 복귀 | stale checkpoint 및 job 상태 갱신 차단 |
| 기사 저장 후 job 등록 실패 | 페이지 트랜잭션 롤백 |
| 임베딩 API 실패 | 기사 유지, job 재시도 또는 FAILED |
| OpenSearch bulk 부분 실패 | 완료 처리 금지, 재시도 가능 |
| 색인 후 DB 완료 전 종료 | 동일 문서 ID로 재처리, 결과 중복 없음 |
| asOf 이후 수집된 과거 기사 | 과거 시점 검색에서 제외 |
| 원문 해시/색인 버전 불일치 및 권한 철회 | 검색 근거 반환 거부 |
| 기존 공시/브리핑/회원·채팅 API | 회귀 테스트 통과 |

H2 등의 단위/통합 시험만으로 실제 MySQL의 unique key·동시 claim·격리 수준 동작을 검증했다고 주장하지 않는다. 실제 MySQL 및 OpenSearch 환경의 통합 테스트를 추가하고, Redis를 사용한다면 실제 Redis 장애/lease 테스트도 추가한다.

## 15. 구현 순서와 인수 조건

### Phase 0 — 분석 및 계약 확정
- [ ] 최신 main/PR 및 기존 데이터·검색·배포 구조 확인
- [ ] 공급자 공식 문서, 이용권, 비용, pagination 계약 확인
- [ ] 내부 Article/Version/Page 계약과 시점 정책 확정
- [ ] 기존 SEC/RAG 재사용 범위와 뉴스 전용 경계 문서화

### Phase 1 — 데이터 수집 및 저장
- [ ] NewsProvider + 첫 공급자 adapter + fake 구현
- [ ] HttpClient 재사용, 제한된 응답/timeout, retry, rate limit 및 cooldown
- [ ] migration, 기사 버전/종목 연결, checkpoint, index job 테이블
- [ ] Cursor/Overlap/페이지 단위 트랜잭션/CAS 및 장애 복구 테스트
- [ ] 단일 실행기 스케줄링 및 중복 실행 정책 (필요 시 lease)

### Phase 2 — 비동기 임베딩 및 색인
- [ ] 영속 job claim/lease/상태/재시도 및 실패 복구
- [ ] 기존 임베딩 어댑터 재사용 여부 검토, 모델/해시 버전 계약
- [ ] 뉴스 OpenSearch 매핑, 결정적 문서 ID 및 부분 실패 검증
- [ ] 색인 지연과 수집 성공 상태 분리 및 운영 지표

### Phase 3 — 검색 서비스와 실제 인수
- [ ] 읽기 전용 뉴스 근거 검색과 as-of/원문/권한 검증
- [ ] 실제 공급자 허용 범위 내 소량 수집 및 원문 대조
- [ ] 기존 공시 검색·브리핑 및 v1/v2 API 회귀 검증
- [ ] 로컬 테스트, 실행 JAR, Docker 이미지, CI 검증 (현행 `deploy/local/verify.sh` 포함 여부 확인)
- [ ] 운영 설정/비용/복구 runbook 및 수집·검색 상태 확인

**완료 판정:** 코드 병합이나 합성 테스트 성공만으로 실제 운영 인수 완료라고 하지 않는다. 테스트, 실제 공급자 검증, 배포, 공개 데이터 품질 확인을 각각 구분해서 기록한다. 실제 공급자 이용권/키/운영 자원이 확보되지 않으면 해당 단계는 HOLD로 명시하고, 운영 공개 및 신규 유료 인프라 도입은 별도 사용자 승인 후 진행한다.

## 16. Codex 작업 지시

이 문서를 그대로 구현하기 전에 최신 저장소를 분석하고 기존 코드와 충돌하거나 과도한 설계는 근거를 제시하여 조정한다. 우선 Phase 0 결과와 예상 변경 파일, migration 번호, 검증 방법을 정리한 뒤 단계별 작은 변경으로 구현한다. 신규 기술 도입 자체를 목표로 하지 않는다. 예측 파이프라인, MLOps, Kafka 브로커는 현재 우선순위에서 제외한다.

각 작업 후 `Review.md` 또는 기존 리뷰 문서 체계에 다음을 남긴다.

- 기존 문제, 변경 내용 및 구조, 기술 선택 이유와 검토한 대안
- 코드 변경 경로, DB/API 계약 변경, 데이터 공급자 계약 근거
- 실제 실행한 테스트 명령, 성공/실패/미실행 및 실패 원인
- 장애 시 복구 방법, 알려진 한계, 미검증 항목 및 다음 작업

학습을 위해 주요 클래스별 호출 흐름과 동시성/트랜잭션 경계를 설명하고, 각 단계의 핵심 코드를 대상으로 직접 수정할 수 있는 실습 문제를 하나씩 제시한다. 실제 운영 데이터 및 배포에 영향을 주는 변경은 명시적 승인 없이 수행하지 않는다.
