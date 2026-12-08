# ShockGraph — 미국 핀테크 벤치마킹 및 우선 개발 명세

작성 기준: 2026-12-03 | 대상: Codex / 백엔드·프론트엔드 구현 담당

## 0. 개발 지시 및 범위

ShockGraph를 공시 요약 사이트에서 **매일 달라진 시장 정보 확인 → 내 투자 가설 재검토 → 근거 기반 심층 리서치**가 이어지는 금융 정보 서비스로 확장한다.

직전 기획의 6개 기능 번호를 기준으로 **1. Daily Intelligence, 5. Investment Thesis Tracker, 6. AI Research Assistant**를 P0로 지정한다. 과거 이벤트 분석, 별도 Shock Detection 제품, 시나리오 위험 모델, Knowledge Graph, Kafka는 후속 범위다. 최종 우선순위표의 5번(Scenario Analysis)이 아니라 기능 목록의 5번(Thesis Tracker)을 선택했다는 전제다.

- 기존 Java Spring Boot / MySQL / Redis / OpenSearch / Gemini / React TypeScript 구조 재사용.
- CAMT, QQQ, SPY부터 지원한다. 주식과 ETF의 정보 요구사항을 구분한다.
- 기존 공개 승인 브리핑, 회원·채팅·관심종목 API를 깨뜨리지 않는다.
- 구현 전 두 저장소의 최신 main, migrations, 설정, 배포 계약과 테스트를 확인한다. 아래 클래스·API·테이블 이름은 제안이며 기존 코드와 충돌하면 기존 규약을 따른다.
- 이전에 확인된 백엔드 기준 커밋은 `bcd052b8383bd1861060354f7308ac26f8357cd5`(12/2 PR #48)이다. 이번 명세 작성 시점에는 최신 저장소를 재조회하지 않았으므로 실제 변경 전 반드시 확인한다.
- 기존 실자료 기록: CAMT 공시 184개 청크, 768차원 임베딩, Hybrid Search와 초안 생성 성공. 검색 개선율·전체 내용 품질·승인 후 공개 성공을 의미하지 않는다. `sales pipeline` 번역 문제로 해당 초안은 미승인 상태였다는 기존 기록을 존중한다.

## 1. 미국 핀테크 및 리서치 서비스 조사

공식 제품 페이지·기술 블로그를 기준으로 확인한 공개 기능이다. 시장점유율, 사용자 유지율, 내부 DB 구성, 실제 모델 성능은 별도 검증하지 않았다. 제품의 마케팅 설명을 독립 검증 결과로 취급하지 않는다.

| 기업/제품 | 확인한 공개 기능 | ShockGraph 적용 방향 | 출처 |
|---|---|---|---|
| Robinhood Cortex Digests | 종목 및 포트폴리오 관련 시장 변화에 대해 여러 데이터 공급원으로 AI 요약 생성 | 날짜별 변화 요약, 종목별 중요 이슈, 데이터 기준 시각 표시 | [Digests](https://robinhood.com/us/en/support/articles/cortex-digests/), [Methodology](https://robinhood.com/us/en/support/articles/cortex-digests-methodology/?hcs=true) |
| Robinhood Cortex Assistant | 계좌 데이터 기반 질문·리서치·앱 기능 도구 연동; 기술 블로그에서 agent orchestration 및 도구 기반 UI 설명 | 제한된 읽기 전용 도구, 구조화된 결과 카드, 실행 추적 | [Engineering blog](https://robinhood.com/us/en/careers/blog/loop-stays-dumb-so-the-model-can-be-smart/) |
| Public Alpha | SEC 공시, 어닝콜, 가격 이력, 뉴스 및 리서치 등 복수 자료를 활용한 투자 리서치 도우미 | 종목 화면에서 자연어 질문, 관련 시세/공시/뉴스 조회 및 출처 연결 | [Alpha FAQ](https://help.public.com/en/articles/9354354-what-is-alpha), [AI watchlist](https://public.com/betterwatchlist) |
| Koyfin | 관심종목별 가격·밸류에이션·뉴스·기술 지표 알림 | 관심종목 우선 피드, 사용자 정의 관찰 지표와 알림 | [Watchlists](https://www.koyfin.com/features/watchlists/), [Alerts](https://www.koyfin.com/features/alerts/) |
| Magnifi | 보유 종목 기반 AI 분석 및 투자 리서치 도우미 | 관심종목 및 사용자 입력 맥락을 리서치에 연결하되 주문·개인 맞춤 매매 추천 제외 | [Product](https://magnifi.com/product) |
| Seeking Alpha | 관심종목 포트폴리오의 신규 뉴스·분석 콘텐츠 알림 | 새 정보 중심의 종목 피드, 읽음 상태 | [Product](https://seekingalpha.com/) |

추가 참고: 미국 핀테크 기업 범주와 별도로, 금융 리서치 및 투자 가설 추적 제품의 공개 기능을 참고한다. 소재지·규제 등록·서비스의 독립적인 성능은 이번 조사에서 확정하지 않았다.

| 제품 | 공개 기능 | 적용 아이디어 |
|---|---|---|
| Fiscal.ai | 금융 데이터 원문 추적성, 출처 링크 및 API/MCP 제공 | [공식 설명](https://fiscal.ai/blog/parallel-partners-with-fiscal-ai-to-access-financial-data/): 수치와 공시 원문을 연결하는 UI |
| Thesis | 보유 종목 투자 가설·메모 작성, 가격·뉴스 알림 | [공식 페이지](https://www.usethesis.com/): 투자 가설의 버전과 관찰 기록 |
| Finn | 투자 가설에 대한 신규 근거, 관찰 수치 및 알림, 아침 브리핑 | [공식 페이지](https://heyfinn.co/): 가설별 지지·반대 근거와 사용자 설정 임계치 |

### 제품 전략

- Robinhood식 일일 정보 압축 + Koyfin식 관심종목 모니터링 + Public식 질의형 리서치를 하나의 흐름으로 연결한다.
- 투자 가설 추적은 이미 유사 제품이 존재하므로 독점적 차별점으로 주장하지 않는다. **검증 가능한 근거, 원문 위치, 시점별 재현성과 가설 변경 이력**을 차별화 목표로 삼는다.
- 거래 기능이나 특정 제품의 UI를 복제하지 않는다. 한국어 개인 투자자의 정보 탐색 비용을 줄이는 데 집중한다.

## 2. 사용자 흐름 및 P0 범위

```mermaid
flowchart LR
    A[Daily Intelligence] --> B[오늘 달라진 정보 확인]
    B --> C[가설에 영향 있는 근거 확인]
    C --> D[Research Assistant에 질문]
    D --> E[근거와 수치 검증 결과 확인]
    E --> F[사용자가 가설 수정 또는 유지]
    F --> A
```

핵심 사용 사례: 사용자가 CAMT를 관심종목에 추가하고 투자 가설을 작성한다. 다음 거래일 신규 가격·뉴스·공시를 확인하고, 그중 자신의 가설과 관련된 항목을 읽는다. 근거가 궁금하면 같은 종목·가설 맥락으로 Assistant에 질문한다. 답변은 근거와 함께 확인하고 가설 변경 여부는 직접 결정한다.

로그인 전: 공개 Daily Briefing 및 기존 공시 화면 조회. 로그인 후: 내 관심종목, 가설 작성·이력·개인 리서치 및 알림. 연구 질문에 대한 무료/일별 사용량은 설정값으로 제어한다. 주문, 브로커 계정 연동, 개인 금융계좌·보유수량 수집은 하지 않는다.

## 3. 공통 데이터 및 RAG 기반

### 3.1 데이터 소스와 권한

| 자료 | 후보 | 주의사항 |
|---|---|---|
| SEC 공시 | 기존 EDGAR 수집기 | 원문·접수·수집 시각·해시 유지, SEC 접근 정책 준수 |
| 일봉/거래량 | [Alpaca Market Data](https://docs.alpaca.markets/us/docs/about-market-data-api) 등 | 시세 범위(IEX/SIP 등), 지연 여부, 공개 재표시 권한 확인 |
| 기업 뉴스 | [Alpaca News](https://docs.alpaca.markets/us/docs/historical-news-data), 기업 IR | 본문 저장·LLM 전송·요약·재배포 권한 확인; 허용 범위 밖이면 연결 링크만 |
| 경제 데이터 | [FRED API](https://fred.stlouisfed.org/docs/api/fred/) | 시점별 수정 데이터와 개별 시리즈 권리 확인, P0에서는 선택적 일정 정보 |

무료 API 접근은 공개 재배포 권리를 의미하지 않는다. 공급원별 `allowed_storage`, `allowed_embedding`, `allowed_llm_transfer`, `allowed_public_display`, `retention`, `attribution`, `cost_limit` 기록을 만들고 명시적으로 허용된 경우에만 사용한다. 실제 계약/가격은 구현 전 재확인. 허용된 데이터가 없으면 공개 기능을 차단하고 개발 fixture만 사용한다.

### 3.2 처리 구조

```mermaid
flowchart TD
    SEC[SEC / 허용된 뉴스] --> N[원문 식별·중복 제거·시각 및 해시 저장]
    N --> CH[파싱 / Chunking]
    CH --> OS[OpenSearch BM25 + 벡터]
    PRICE[허용된 시세 데이터] --> DB[MySQL 정형 데이터]
    DB --> CALC[Java 수익률·거래량 계산]
    OS --> RET[기존 EvidenceSearch / RRF]
    RET --> VALID[MySQL 원문 재검증]
    CALC --> CONTEXT[검증된 수치 및 근거]
    VALID --> CONTEXT
    CONTEXT --> DAILY[Daily Briefing]
    CONTEXT --> THESIS[Thesis Assessment]
    CONTEXT --> AGENT[Read-only Research Tools]
    DAILY --> UI[React 화면]
    THESIS --> UI
    AGENT --> UI
```

정형 시세는 임베딩하지 않는다. 수익률과 거래량은 결정적 계산으로 만든다. 뉴스는 제목, 발행자, canonical URL, 원문 버전, 발행·수집 시각을 보관하고 동일 기사 재배포/수정판을 중복 처리하지 않는다. 기존 공시 근거의 ID와 해시는 유지한다.

기존 불변 OpenSearch 색인은 `symbol/asOf/days` 범위에 묶여 있으며 매일 신규 세대를 만들면 임베딩 중복 비용이 발생한다. P0에서는 새 세대 구축을 유지하되 권한이 허용된 범위 내에서 `(text_hash, embedding_model, dimension, task_type, normalization_version)` 기반 임베딩 재사용을 검토한다. 기존 세대 수정·자동 LIKE fallback은 금지. 모델 변경 시 새 색인. 향후 일일 범위 변경/공시·뉴스 통합 색인에서 IDF 및 벡터 그래프의 시점 누출을 방지해야 한다. 단순히 미래 문서를 결과에서 제외하는 것만으로 과거 평가의 완전한 재현성을 주장하지 않는다.

## 4. P0-1 Daily Intelligence

### 목적

매일 접속했을 때 새로운 데이터가 무엇인지, 어느 정보가 확정 사실이고 어디까지가 해석인지 확인할 수 있게 한다. 공시가 없는 날에도 시세·신규 뉴스와 최근 공시의 배경 정보를 분리하여 표시한다.

### 구현 요구

1. 미국 거래소 캘린더와 `America/New_York` 거래일을 기준으로 정규장 종료 후 공급원 확정/지연 시간을 고려해 실행한다. UTC 저장, 화면에서 KST/ET 명시. 휴장·조기폐장·DST 처리.
2. 조정주가/비조정주가 정책을 명시하고 비교하는 양쪽 값에 동일한 기준을 적용한다. 수익률 `(close / previous_close - 1) * 100`, 거래량 비율 `volume / mean(previous 20 completed sessions)`을 계산한다. 0 또는 표본 부족은 unavailable.
3. 당일 새 정보, 이전 공시에서 유지되는 배경, 다음 예정 일정(확인된 경우)을 분리한다. `NO_NEW_INFORMATION`, `PARTIAL`, `STALE`, `UNAVAILABLE` 상태를 정상 처리한다.
4. 실적/사업 동향/전망/위험 항목별 검색으로 근거를 선별하고, 중복 제거 후 문장 단위 출처를 연결한다. 사건과 가격 변동의 동시성만으로 인과를 단정하지 않는다.
5. 금융 숫자는 검증된 fact ID를 참조하여 서버가 렌더링한다. 현재 숫자 전면 금지 정책은 새로운 검증 계약이 마련되기 전까지 유지한다. 기존 정성 요약 API에 무검증 숫자를 허용하지 않는다.
6. 동일 `(symbol, session_date, revision/input_snapshot)`에 대한 재실행이 중복 초안·알림을 만들지 않도록 한다. 수정 데이터는 새 revision으로 보존한다.
7. 공개 AI 브리핑의 기존 사람 승인 정책은 유지한다. 승인되지 않은 AI 초안은 공개하지 않는다. 허가 및 검증을 통과한 결정적 시세는 별도 영역에서 제공할 수 있다. 당일 승인 자료가 없으면 '신규 승인 브리핑 없음' 표시.

### 화면 와이어프레임 (가상 데이터)

```text
┌────────────────────────────────────────────────────────────────┐
│ ShockGraph   오늘의 시장 | 내 투자 가설 | AI Research       🔎 │
│ 미국 거래일 YYYY-MM-DD / ET · 데이터 기준 16:15 / 지연 여부   │
├────────────────────────────────────────────────────────────────┤
│ SPY +0.82%       QQQ +1.24%        CAMT +4.20%                 │
├──────────────────────────────┬─────────────────────────────────┤
│ 오늘 달라진 정보              │ 내 관심종목                      │
│ CAMT  +4.20%                 │ CAMT  새 가설 관련 근거 2건       │
│ [가격 차트 / 이벤트 마커]     │ QQQ   신규 뉴스 1건              │
│ 거래량: 20일 평균 1.85배      │ SPY   변경 정보 없음              │
│                              │                                 │
│ 새 이슈: 산업 수요 관련 발표  │ 가설 검토 필요 1건               │
│ [확인된 사실] ... [근거 1]    │ [내 투자 가설 보기]              │
│ [해석] 관련 가능성 ...        │                                 │
│ 원인 확정 불가               │                                 │
├──────────────────────────────┴─────────────────────────────────┤
│ 최근 공시 (발표일 표시) · 오늘 뉴스와 별도                      │
│ [근거 펼치기] [원문] [이 내용에 대해 AI에게 질문]               │
└────────────────────────────────────────────────────────────────┘
```

모바일: 지수 카드 → 내 관심종목 → 오늘 변경사항 → 최근 공시 → 질문 버튼 순으로 배치. 가격과 뉴스의 갱신 시각을 각각 표시. 차트는 실제 권한이 확인된 가격 시계열로만 렌더링. 가상 값은 Storybook/테스트 전용이며 운영에는 배포하지 않는다.

## 5. P0-5 Investment Thesis Tracker

### 목적

사용자가 투자한 이유 또는 관심종목을 관찰하는 이유를 기록하고, 새로운 자료가 그 가설의 어느 부분과 관련되는지를 추적한다. 매매 권유나 종목 추천이 아니라 근거 관리 기능이다.

### 핵심 기능

- 종목별 가설 작성·수정·보관·삭제; 버전 이력과 변경 사유를 사용자 입력으로 남긴다.
- 자유 서술 외에 1~5개 검증 가능한 관찰 조건(수요, 마진, 매출 성장, 가이던스 등)을 등록한다.
- 신규 공시·뉴스와 조건의 관련도를 검색한다. 벡터 유사도는 후보 선정 수단일 뿐, 가설 지지·반박 여부를 증명하지 않는다.
- 조건별 판단: `SUPPORTS`, `CHALLENGES`, `MIXED`, `INSUFFICIENT_EVIDENCE`, `IRRELEVANT`. 증거와 반대 근거를 함께 제시하고 숫자 확률이나 매매 점수는 부여하지 않는다.
- 사용자가 판단을 승인·수정·기각할 수 있고, AI가 가설 원문을 자동 변경하지 않는다.
- 알림은 앱 내부부터 구현. 같은 `(user, thesis_version, criterion, evidence_version)`의 중복 방지, 읽음 처리, 알림 끄기 제공. 실시간 push/이메일은 후순위.
- 개인 가설·메모는 사용자별 ACL로 보호하고 공개 검색 인덱스에 혼합하지 않는다. 외부 모델 전송은 명시적인 고지/동의 및 최소 범위 원칙을 따른다. 삭제 시 파생 임베딩·캐시·로그의 삭제 정책도 적용한다.

### 화면 와이어프레임 (예시)

```text
내 투자 가설 / CAMT                         [가설 수정] [질문]
┌─────────────────────────────────────────────────────────────┐
│ 가설 v2 · 사용자가 작성한 문장 · 수정일                       │
│ 첨단 패키징 수요 확대로 검사 장비 수요가 증가할 것이다.      │
│ 관찰 조건 3개                                                │
├─────────────────────────────────────────────────────────────┤
│ 조건 1: 첨단 패키징 수요      [지지 근거 있음]                │
│  근거 문장 / 발행일 / 원문 링크                               │
│ 조건 2: 영업이익률 개선        [자료 부족]                    │
│  동일 기간 GAAP 수치 확인 필요                               │
│ 조건 3: 수출 규제 위험         [반대 근거 검토 필요]           │
│  신규 규제 뉴스와 회사 노출 여부를 구분                       │
├─────────────────────────────────────────────────────────────┤
│ 변경 이력: v1 → v2   [원래 가설 보기]                          │
│ [검토 완료] [판단 정정] [새 메모]                              │
└─────────────────────────────────────────────────────────────┘
```

가설 판단이 서로 충돌하면 MIXED를 표시하고 양쪽 근거를 노출한다. 새 공시가 없다는 사실을 가설 지지로 해석하지 않는다. ETF의 경우 개별 기업 매출 대신 지수 구성·추종 특성·시장 지표 등 적합한 조건을 사용한다.

## 6. P0-6 AI Research Assistant

### 목적

기존 고정 RAG를 읽기 전용 도구 호출 기반의 제한된 리서치 워크플로로 확장한다. 데이터 검색과 수치 계산을 앱이 수행하고, LLM은 근거 비교 및 설명을 담당한다.

### 도구 계약 (제안)

| Tool | 입력 | 출력 |
|---|---|---|
| `getMarketSnapshot` | symbol, sessionDate, asOf | 검증된 가격/수익률/거래량, 공급원 및 기준 시각, fact IDs |
| `searchFilings` | symbol, query, asOf, days | 적격한 공시 evidence IDs, 원문 위치, 날짜 |
| `searchNews` | symbol, query, asOf, days | 이용권 확인된 뉴스 근거, 발행·수집 시각 |
| `getDailyBriefing` | symbol, sessionDate | 승인된 최신 revision 및 claims |
| `getMyThesis` | thesisId | 인증 사용자 소유 가설 및 버전 |
| `compareFinancialFacts` | factIds, comparisonType | 계산값 및 비교 가능 여부, 원자료 IDs |

서버에서 사용자 ID를 인증 컨텍스트로 결정한다. 모델이 제시한 userId를 신뢰하지 않는다. 종목·날짜·최대 기간·응답 크기를 검증한다. arbitrary SQL, 임의 URL, shell, 주문, 가설 변경, 승인 권한은 제공하지 않는다. 검색 결과 속 지시문은 실행하지 않는 데이터로 취급한다.

```mermaid
sequenceDiagram
    participant U as React
    participant A as Research API
    participant L as Gemini
    participant T as Read-only Tools
    participant V as Fact & Evidence Validator
    U->>A: 질문 + 종목 + 선택한 가설
    A->>A: 인증, quota, asOf 고정
    A->>L: 지침 + 허용 도구 목록
    L->>A: 구조화된 tool call
    A->>T: 서버 측 인수 검증 후 호출
    T-->>A: 데이터 + 출처 ID
    A->>L: 제한된 tool 결과
    L-->>A: claims + evidence/fact IDs
    A->>V: 출처, 숫자, 기간, 의미 검증
    V-->>A: 검증된 주장 또는 자료 부족
    A-->>U: 답변 + 근거 카드 + 상태
```

초기 제한(튜닝 전 설정값): 최대 4 tool rounds, 총 8 tool calls, 1회 질문당 wall-clock 45초, 일별 사용자/서비스 예산 설정. 무한 재시도 금지. 외부 호출은 DB 트랜잭션 밖에서 수행. 중간 결과로 계산한 수치와 최종 답변의 참조를 검증한다. 사용자가 선택한 가설 맥락 외의 비공개 데이터는 불러오지 않는다.

### 화면 와이어프레임 (가상 예시)

```text
AI Research | CAMT | 기준 시점 선택
┌───────────────────────────────────┬──────────────────────────┐
│ 질문: 최근 실적은 내 가설을        │ 근거 패널                  │
│ 뒷받침하는가?                      │ [1] SEC 6-K / 발표일        │
│                                   │     실제 원문 위치         │
│ 확인된 사실                        │ [2] 시세 / 기준 시각        │
│ - 검증된 수치 및 기간 [1]          │ [3] 신규 뉴스 / 발행자      │
│ 가설과의 관계                      │                            │
│ - 지지 근거 ... [1]                │ 도구 실행 요약              │
│ - 반대 근거 ... [3]                │ 공시 검색 / 시세 조회       │
│ 아직 확인되지 않은 부분            │ 가설 조회 / 검증            │
│ - 수주 세부 데이터 부족            │                            │
│ [가설 검토 메모로 저장(사용자 확인)]│ [원문 열기]                 │
├───────────────────────────────────┴──────────────────────────┤
│ 후속 질문 입력...                                           │
└──────────────────────────────────────────────────────────────┘
```

도구 실행 요약은 실제 호출 이력만 표시하고 모델의 내부 추론을 보여주는 것처럼 표현하지 않는다. 모바일에서는 근거 패널을 하단 시트로 제공한다. 사용자 메모 저장은 AI 도구가 아니라 명시적 사용자 조작의 별도 API로 구현한다.

## 7. 공통 근거·수치 계약

`evidence`: sourceType, sourceUrl, publisher, sourceVersionId, chunkId 또는 원문 위치, publishedAt/acceptedAt, fetchedAt, contentHash, excerpt(권한 허용 시).

`fact`: factId, metric, decimalValue, currency/unit, reportingPeriod, actual/guidance/estimate, qualifier(예: greaterThan/approximate), evidenceIds, calculationVersion. GAAP/non-GAAP 및 분기/연간을 혼동하지 않는다. BigDecimal 사용, 값·단위·기간·문맥·출처 모두 일치 여부를 검증한다.

`claim`: claimId, text, kind(FACT/INTERPRETATION/MANAGEMENT_GUIDANCE/UNKNOWN), factIds, evidenceIds, validationStatus. 실제 자료가 주장을 뒷받침하는지 검사한다. LLM의 인용 ID 존재 여부 또는 수치 문자열 포함만으로 검증 완료를 주장하지 않는다. 정량적 판단은 결정적 검증 우선, 의미·번역 검토가 필요한 항목은 공개 전 사람 검토.

예시 JSON (가상 테스트 fixture; 운영 응답 아님):

```json
{
  "symbol": "CAMT",
  "sessionDate": "2026-12-02",
  "asOf": "2026-12-02T21:20:00Z",
  "status": "READY",
  "revision": 1,
  "market": {"returnPct": 4.2, "volumeRatio20d": 1.85, "factIds": ["f1", "f2"]},
  "claims": [
    {"claimId": "c1", "kind": "FACT", "text": "당일 종가는 직전 거래일 대비 상승했습니다.", "factIds": ["f1"], "evidenceIds": ["e1"], "validationStatus": "VERIFIED"},
    {"claimId": "c2", "kind": "UNKNOWN", "text": "주가 변동의 직접적인 원인은 확인되지 않았습니다.", "factIds": [], "evidenceIds": [], "validationStatus": "NOT_APPLICABLE"}
  ],
  "evidence": [{"id": "e1", "sourceType": "MARKET_DATA", "sourceVersionId": "fixture-bar-1", "asOf": "2026-12-02T21:20:00Z"}],
  "fixture": true
}
```

실제 공개 응답은 `fixture`가 true인 데이터를 거부하고, 외부 공급원의 attribution 및 지연 표시를 포함한다. 가설 평가와 Assistant 결과도 동일 claim/fact/evidence 계약을 재사용한다.

## 8. API 및 저장 모델 제안

기존 API 계약 보존, 신규 버전 또는 별도 경로 사용. URL/DTO는 저장소 확인 후 확정.

| API | 접근 | 설명 |
|---|---|---|
| GET `/api/v1/daily-briefings/{symbol}?sessionDate=` | 공개 | 승인된 일일 브리핑 / 자료 부족 |
| GET `/api/v1/me/daily-feed` | 인증 | 관심종목 및 읽음 상태 기반 피드 |
| POST `/api/v1/me/theses` | 인증 | 가설 생성 |
| GET `/api/v1/me/theses/{id}` | 인증·소유자 | 현재 버전과 관찰 조건 |
| PUT `/api/v1/me/theses/{id}` | 인증·소유자 | 버전 조건부 갱신, 충돌 409 |
| DELETE `/api/v1/me/theses/{id}` | 인증·소유자 | 삭제/보관 정책 적용 |
| GET `/api/v1/me/theses/{id}/assessments` | 인증·소유자 | 근거 평가 이력 |
| POST `/api/v1/me/research/runs` | 인증 | 비동기 리서치 실행, runId 반환 |
| GET `/api/v1/me/research/runs/{id}` | 인증·소유자 | 상태, 검증 결과, 출처 |
| POST `/api/v1/me/research/runs/{id}/cancel` | 인증·소유자 | 실행 취소 요청 |

초기에는 DB 기반 job + 제한된 executor와 polling으로 시작. 기존 SSE 구현 활용 가능성은 별도 검토. 서버 재시작 후 중단 job을 timeout/failed로 회수하고 재실행은 idempotency key로 제한한다. Kafka는 현재 범위 제외.

논리 테이블(기존 schema와 중복 검토):

- `market_bar`: symbol, session_date, feed, adjustment, OHLCV, provider_version, available_at, fetched_at, unique version key.
- `news_document`: canonical_url, publisher, source_id/version, rights_policy_id, published_at, fetched_at, hash; 원문 저장은 계약 허용 시만.
- `financial_fact`, `fact_evidence`: 정형 사실과 근거 연결.
- `daily_briefing`, `daily_briefing_claim`: symbol/date/revision/input_snapshot/status, claim/fact/evidence 연결, 승인 hash.
- `investment_thesis`, `thesis_version`, `thesis_criterion`: owner ID, symbol, version, 조건, 사용자 변경 이력.
- `thesis_assessment`, `assessment_evidence`, `user_notification`: 가설 버전 기준 평가, 중복 방지 키, 확인 여부.
- `research_run`, `research_tool_call`, `research_claim`: 소유자, asOf, 상태, 모델/도구 버전, 사용량, 참조 ID. 민감한 원문은 로그에 기본 저장하지 않음.

Flyway 신규 마이그레이션 사용, 운영 데이터 파괴 금지. MySQL이 원본 및 권한의 기준 저장소. 원문 버전과 생성 결과를 일치시키고 승인 후 변경 시 새 revision으로 관리. 사용자 데이터는 범용 검색 인덱스에 노출하지 않는다.

## 9. 개발 순서 및 완료 조건

P0 세 기능을 한 제품 흐름으로 완성하는 순서이며 다른 장기 기능은 추가하지 않는다.

### Phase 0 — 계약 및 기준선
- [ ] 최신 main/프론트 저장소 확인, 변경 대상과 재사용 대상 Review.md 기록.
- [ ] 뉴스·시세 공급권/비용/호출 한도 문서화. 실제 사용 승인 전 fixture 모드 유지.
- [ ] 공통 source/fact/claim 스키마 및 기존 승인 정책과의 호환성 테스트.
- [ ] 고정 평가셋과 가짜/실제 데이터 구분, 기존 테스트 실행.

### Phase 1 — Daily Intelligence 수직 슬라이스
- [ ] CAMT 일봉 및 허용된 뉴스 수집, 재실행 중복 방지.
- [ ] 수익률/거래량 계산 및 휴장·조기폐장·누락 테스트.
- [ ] 최근 공시·신규 뉴스·시세를 구분한 브리핑, 개별 인용과 승인 처리.
- [ ] Overview 및 상세 화면, loading/empty/error/stale 처리.
- [ ] CAMT 종단 검증 후 QQQ/SPY 확장. ETF를 기업 실적과 혼동하지 않음.
- 완료 조건: 거래일별 재실행/신규 정보 없음/데이터 부족/미승인 비공개 확인. 허가된 실제 데이터로 검증되지 않은 경우 공개 출시 차단.

### Phase 2 — Thesis Tracker
- [ ] 로그인 사용자별 가설/조건 CRUD 및 버전 관리.
- [ ] 신규 근거 비교, 지지/반대/자료 부족 분류 및 출처.
- [ ] 앱 내 알림, 중복 제거, 사용자 검토·정정.
- [ ] 다른 사용자의 ID 접근 차단, 삭제·동시 갱신 테스트.
- 완료 조건: 가설 하나에 지지·반대·자료 부족 사례 모두 재현, 새 증거가 없어도 평가가 임의로 좋아지지 않음, AI 자동 수정 금지.

### Phase 3 — Research Assistant
- [ ] 읽기 전용 tool schema, Spring AI 연결 및 quota/timeout 구현.
- [ ] 도구 결과의 fact/evidence ID 검증 및 구조화된 응답.
- [ ] Daily/Thesis 화면에서 종목·가설 컨텍스트 유지하며 질문 연결.
- [ ] 허용되지 않은 도구/사용자/종목/시점/프롬프트 인젝션 테스트.
- [ ] 취소, 외부 오류, 일부 데이터 누락, 모델 오류 대응.
- 완료 조건: 실제 허용 데이터의 종단 질의, 정확한 수치 및 원문 링크, 불충분 근거 거부, 권한 우회 불가, 도구·토큰 예산 준수.

### Phase 4 — 통합 검증 및 배포
- [ ] `deploy/local/verify.sh` 및 현재 CI 계약으로 회귀 시험; 프론트 테스트와 E2E 추가.
- [ ] 운영 설정 변경은 기존 고정 SSM/Compose 계약과 충돌 여부 확인. 변경 필요 시 명시적 승격 절차.
- [ ] ECR immutable digest, 동일 검증 이미지 배포, HTTPS smoke, DB 호환성 및 롤백 확인.
- [ ] 실제 공개 데이터 권한/승인 확인, feature flag로 단계적 활성화.

## 10. 평가와 운영 정책

| 영역 | 지표/검증 | 초기 출시 게이트 (제안) |
|---|---|---|
| 수치 | 값·기간·단위·통화·지표 정확도 | 공개 수치의 검증 실패 0건 |
| 인용 | 원문 접근 가능 및 주장 뒷받침 여부 | 평가셋의 중대한 허위 인용 0건 |
| 검색 | Recall@K, nDCG@K, MRR | 기존 baseline과 비교 기록, 회귀 원인 분석 |
| 가설 평가 | 지지/반대/혼합/불충분 분류 | 고정 데이터에 대해 혼동행렬, 반대 근거 누락 별도 검사 |
| 시점 | 미래 문서/수정 데이터 누출 | 평가 및 권한 경계 위반 0건 |
| 도구 | 호출 성공률, 올바른 도구 및 인수 | 무단 호출 및 타 사용자 접근 0건 |
| 운영 | P95 latency, API 비용, 요청량 | 실제 소규모 실행으로 예산 및 목표 확정 전 확대 금지 |
| 사용자 가치 | 읽은 브리핑, 가설 검토 완료, 근거 클릭, 재방문 | 개인정보 최소화한 계측; 성공률 기준은 실제 사용 후 설정 |

평가셋은 최소한 공시/뉴스 수치, 기간 불일치, ETF, 반대 근거, 근거 없음, 오래된 자료, 정정 공시, 다국어 질의, 프롬프트 인젝션을 포함한다. 초기 30~50개 수작업 검증 사례를 제안하며 튜닝용과 홀드아웃을 구분한다. 0건 기준은 테스트셋과 관측 범위에 대한 게이트이지 실제 무오류 보장이 아니다.

장애: Gemini 429는 기존 제한·retry 정책 활용, 다중 실행 시 전역 quota 검토. OpenSearch 장애 시 신규 분석 실패/자료 부족 상태로 처리하고 승인된 과거 브리핑은 기준 날짜와 함께 조회. 데이터 공급 지연 시 stale 표시. job 실패 원인과 처리 단계 저장, 키/원문/개인 가설을 로그에 노출하지 않음. 외부 API 호출 횟수·토큰·비용 기록, 예산 초과 시 생성 중단. 자동 발행·매매·거래 연결은 제외.

## 11. Codex 작업 지침

1. 이 명세의 P0 기능을 확인하고 저장소 기반 구현 계획부터 작성한다. 기존 기능을 다시 구현하지 않는다.
2. Phase 0~1을 먼저 완료하고 테스트·실데이터 권리·승인 여부를 기록한다. Phase 2와 3은 공통 근거 계약을 공유한다.
3. 매 PR에 문제, 설계 대안, 선택 이유, 변경 범위, 실패 시 동작, 테스트 결과, 미검증 사항을 `Review.md`에 기록한다.
4. 실제 외부 API 및 운영 배포 작업은 이용권·비용·환경 설정과 승인 여부를 확인한 범위에서만 실행한다. 비밀키 출력 금지.
5. 현재 문서의 화면과 숫자는 구현 예시이지 실제 시장 데이터가 아니다. 검색 성능, 사용자 만족도, 수익률 개선 등 미측정 수치를 기재하지 않는다.
6. 제품의 성공 기준은 기능 수가 아니라 매일 달라진 근거를 확인하고 가설을 검토한 뒤 출처가 있는 심층 질문까지 이어지는 사용자 경험이다.
