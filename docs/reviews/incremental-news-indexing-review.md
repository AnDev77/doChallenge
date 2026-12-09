# 뉴스 증분 수집·영속 비동기 색인 리뷰

2026-12-09 KST. 사용자 요청대로 로컬 구현·WSL 검증·로컬 commit만 수행한다. GitHub/Actions/운영 AWS 변경은 하지 않는다. 원본 명세와 [후속 계획](../daily/news-ingestion-follow-up-plan.md)을 기준으로 수집/색인 분리 단계를 구현한다. 실제 공급자/유료 Gemini/사용자 공개 인수와 합성 자료의 소프트웨어 검증을 구분한다.

## 데이터·실행 구조

V9는 기존 SEC/V8 고정 Daily 표와 별도로 provider budget/수집 checkpoint/원본 page/기사·버전·종목 연결/색인 job/청크 벡터 캐시/UTC 일일 임베딩 예산을 추가한다. 공개 API·기존 승인본·동결 인덱스는 변경하지 않는다.

`NewsCollectionService`→`NewsProvider/AlpacaNewsProvider`→`NewsRepository.savePage`→checkpoint CAS 순서다. HTTP/본문 제한·retry는 DB 트랜잭션 밖에서 수행한다. 기사/버전/종목/원본 page와 job 등록은 하나의 짧은 트랜잭션이다. 네 번째 page가 실패하면 앞선 page는 남고 upper는 유지한다. 모든 page가 성공해야 고정한 조회 상한으로 전진한다. 상한은 마지막 기사 발행 시각이 아니다. overlap은30분, 최초lookback1일·처리 지연15분·수집deadline2분/lease5분·page100/전체20MB가 초기 설정이다. 긴 밀림은7일씩 이어서 처리하고 미조회 구간을 건너뛰지 않는다. 명시 reconcile은8일 이하 구간을 다시 읽고 checkpoint를 전진시키지 않는다.

provider 전체 DB lease는 같은 계정 예산을 쓰는 복수 종목 수집기를 직렬화한다. scope lease/revision/fence를 DB에서 재확인하며 만료된 이전 소유자의 저장/체크포인트/해제가 새 소유자를 덮어쓰지 못한다. 단일 실행기의 one-shot operator를 제공하며 두 번째 자동 scheduler/Redis lock/Kafka는 추가하지 않는다.

`ProviderRequestBudget`는 모든 최초 호출과 retry에 같은 spacing/cooldown을 적용한다. 최대4회, 5xx/일시적 통신 오류의 제한된 지수 backoff+jitter, 429의 초/HTTP-date Retry-After를 처리한다. 서버가 작업 deadline보다 긴 대기를 요구하면 조기 재호출하지 않고 재실행 시각을 저장한다. 401/403/스키마/크기 오류는 일반 retry 대상이 아니다. 기존 재사용 HttpClient/고정 호스트/redirect 금지/전체 body 제한·인터럽트 취소를 재사용한다.

`NewsIndexWorker`는 별도 프로세스에서 durable job을 원자적으로 claim하고 외부 임베딩/색인은 TX 밖에서 한다. RUNNING token/lease/시도와 단조 write_fence를 둔다. cache는 원문 버전·chunk/model/dimensions/mapping 계약·해시가 맞을 때만 재사용한다. 임베딩 호출 의도를 외부 호출 전에 DB에 기록하고 계약별 UTC 일일 예산을 함께 확인한다. 일일/작업 예산 기본600, 작업당청크200·재시도4/worker한번최대5job·10분이다. 시간 초과 뒤 같은 worker의 아직 끝나지 않은 외부 호출과 추가 호출이 겹치지 않도록 permit을 유지한다. 제한된 프로세스 실행 예산도 함께 사용한다.

`NewsSearchIndex`는 뉴스 전용 `sg-news-v1-계약해시`에 결정적 job/chunk ID로 쓴다. 외부 version=fence로 이전 worker의 늦은 쓰기를 차단한다. bulk HTTP200만으로 성공하지 않으며 모든 item과 readback·청크/원본/계약을 확인한 뒤 job을 완료한다. 외부 색인 후 DB 완료 전에 종료되어도 같은 ID/캐시로 재처리한다. 성공 작업을 재수집 때문에 PENDING으로 되돌리지 않는다. FAILED 명시 requeue도 write_fence·누적 호출 수를 되돌리지 않는다. 외부 호출 exactly-once를 주장하지 않는다.

`NewsEvidenceSearch`는 내부 읽기 전용 도구다. BM25/vector/RRF를 제공하고 DB의 최신 관측 버전·READY job·현재 권한·출처 해시/원문·발행/최초 관측 시각을 재검증한다. 이후 관측된 과거 기사는 과거 asOf에서 제외한다. 새 수정본이 pending이면 과거 버전으로 조용히 대체하지 않는다. 나중에 추가된 종목 연결도 원본 page로 검증한다. INDEXING/INDEX_FAILED/PARTIAL/NO_RESULTS/SOURCE_RESTRICTED를 구분한다. 후보는DB검증버전5000/엔진각100·반환30까지이며 scope초과는 명시 실패다. 이 수치를 검색 평가 성과로 표현하지 않는다.

## 발생한 오류와 수정

첫 컴파일에서 기존 package-private JSON 접근을 발견해 adapter 전용 strict JSON 파서로 수정했다. 첫 실제 MySQL8시험에서는 provider 소유권/동시 claim의 교착상태와 `INSERT IGNORE`가 CHECK 오류를 숨겨 기사만 커밋하는 문제가 재현됐다. 중복 key만 처리하는 upsert로 바꾸고 READ_COMMITTED·짧은TX·lock경쟁만 최대4회 재시도로 수정했다. 원본 저장+job 등록 실패 rollback과 동시 claim/만료 회수 시험이 수정 근거다. 임베딩/HTTP를 TX 재시도에 넣지 않는다.

## 검증 기록과 남은 범위

집중 시험·전체 로컬/JAR/Docker·WSL prod 프로필 결과는 실행 후 아래에 정확히 기록한다. 이전 실패 로그는 별도로 보존한다. WSL 운영 프로필 시험은 운영과 같은 이미지/프로필·실제 MySQL/Redis/OpenSearch를 사용하되 전용 로컬 DB/loopback 포트·시험 전용 provider/합성3차원 임베딩으로 실행한다. 시험 클래스는 JAR에 포함하지 않고 해당 확인에서만 mount한다. 실제 Alpaca/Gemini 성공이나 AWS 배포 성공이 아니다.

Alpaca의 sort=updated date만으로 과거 수정 기사 전체를 증분 조회할 수 있다고 단정하지 않는다. overlap/명시 reconciliation을 제공하되 임의 지연/삭제 알림의 완전 탐지는 보장하지 않는다. 실제 계정 권리·feed coverage·현재 발행인/종목 자료 품질은 실자료 인수에서 확인한다. raw page/버전·최초 관측은 보존하며 권한 제한을 재수집으로 해제하지 않는다.

기존 Daily 생성은 V8의 고정 입력/승인 계약을 유지한다. 새 읽기 도구를 Daily/Agent의 자동 생성 입력으로 전환할 때는 버전 집합을 고정해 생성 입력 hash에 포함하는 후속 연결이 필요하다. 임의 자유 질문 Agent 전체·자동 승인·외부 운영 예약은 이번 단계가 아니다. 뉴스 검색/색인 코드와 실제 뉴스 사용자 공개 완료를 혼동하지 않는다.

## 학습 흐름과 Learner's High 대조

p.6 저장 정합성: 기사+job원자성·checkpoint CAS·최초 관측 보존. p.9~10 관측: 수집 upper/지연·job상태/최고대기·UTC임베딩호출. p.12 실제MySQL/OpenSearch에서 경쟁·부분실패·복구·시점·변조 검증. p.13 모델 비용/수치 근거: 이미 저장한 벡터 재사용·명시 예산·출처 제한과 기존 승인 경계다. 실제 성능/품질/비용 감소는 실측 전 완료형으로 쓰지 않는다.

연습1: 4번째page를실패시키고 checkpoint유지·재수집중복없음을확인한다. 연습2: lease회수전token으로 complete/index를시도해 DB와검색엔진모두거부하는지확인한다. 연습3: 과거발행/미래관측기사를넣고 과거조회에서제외되는지설명한다. 코드 진입점은 NewsCollectionService→NewsRepository, NewsIndexWorker→NewsSearchIndex, NewsEvidenceSearch다.

## 최종 로컬·WSL 운영 프로필 결과 — 2026-12-09

표준 verify.sh: Java304개·실제 MySQL13개·기존 OpenSearch5개·뉴스 MySQL+OpenSearch 통합3개 모두 실패/오류/생략0. 인프라11개·실행 JAR·Docker·LOCAL_VALIDATION_PASSED. 전체 실행7분43초와 별도 이미지 빌드를 완료했다. 보존 로그 incremental-news-full-validation-20261209.log, SHA2568607c185c61aa56df1cb2d2a90a2de8318662852b1a8da1f820e4ece29395856. 로컬 manifest list sha256:4fc1d003e1796b186077bf36152bfb1972c6ea594714c0417e2df6d164ff4b5e는 ECR 배포 digest가 아니다.

verify-news-production.sh: 같은 제품 이미지의 prod 프로필·새 로컬 MySQL/Redis/OpenSearch에서 WSL_NEWS_PIPELINE_ACCEPTANCE_V1 및 WSL_NEWS_PRODUCTION_PROFILE_PASSED 확인. 신선한 V1~V9 Flyway/hibernate validate, 실제 제품 클래스 로딩, 수집→INDEXING→색인→BM25/vector/RRF, 실제 production 검색 bean의 계약 격리, healthUP·공개 daily 미승인/합성 비노출·POST401/403·Vercel Origin CORS를 확인했다. 테스트 entry/classes는 JAR에 없고 추가 mount에 제품 클래스가 없음을 검사했다. 보존 로그 incremental-news-wsl-production-20261209.log, SHAbff03ecb93dd516eeb2784418bae940a2e529ef82a8de01bf568982122aa52d0.

이는 WSL에서 운영 프로필/저장소/이미지를 확인한 로컬 인수다. AWS IAM/네트워크·실제 인증서/외부 제공자 지연·실제 Alpaca/Gemini 품질/예약/사용자 공개는 검증하지 않았다. 합성 provider/3차원 벡터이며 실제 운영 데이터가 아니다. GitHub·Actions와 .github/workflows 변경 및 원격 배포는 하지 않았다. 새 원문 검색은 내부 도구이며 기존 Daily 공개본의 승인 계약을 유지한다.

실제 제품 JAR의 NewsPipelineOperator status도 prod/nonweb으로 실행해 WSL_NEWS_OPERATOR_STATUS_PASSED를 확인했다. 모델 키 없이 SUCCEEDED1·checkpoint revision1·문서 embedding 예약1을 읽고 정상 종료했다. 첫 별도 상태조회는 시험 컨테이너가 이미 종료된 상태여서 연결 거부로 실패했다. 해당 실패를 보존하고, 같은 WSL 세션에서 compose up --wait 후 상태조회하도록 실행 순서를 보완해 재검증했다. 종료 원인은 이 검사로 확정하지 않았고 OOM=false를 확인했다. 원본/작업/체크포인트는 볼륨에 남아 재기동 후 조회됐다. 합성 로컬 환경의 결과다.
