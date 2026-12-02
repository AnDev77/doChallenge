# OpenSearch 도입 및 운영자 검증 — 2026-12-01

사용자 결정: Lucene/Qdrant 후보 비교 대신 OpenSearch를 사용한다. Java·MySQL·Gemini·사람 승인·ECR 배포 경계를 유지한다. 이 변경은 검색 어댑터와 격리 시험 환경이며 운영 검색 서버 배치·실제 임베딩 검색 품질 검증 완료를 의미하지 않는다.

## 오늘의 작업 카드

- 목표: BM25/vector/hybrid 전략, 고정 시점 색인, Java 생성 연결, 원문 재검증, 실제 검색 엔진 CI.
- 완료 시험: 기존 Java/Redis 전체 시험·JAR, 실제 OpenSearch의 512개 초과 검색·벡터/RRF 연결·미승인 비공개·원문 변조/버전 교체 차단.
- 외부 입력/운영 분기: 검색 엔드포인트·인증·자원 배치와 월 비용. 기존 EC2에 무조건 추가하지 않는다. 실제 Gemini 키는 기존 보호 설정을 이용하고 채팅/로그에 출력하지 않는다.
- 미검증: 실제 한국어 질문 정답 세트, Gemini 임베딩 품질/지연/비용, 검색 서버 운영 장애 복구, 수평 확장. 합성 벡터 통합 시험을 실제 의미 검색 성능으로 기록하지 않는다.

## 구조

`EvidenceSearch` 인터페이스 아래 기존 LIKE와 `OpenSearchEvidenceSearch`를 선택한다. OpenSearch 구현은 BM25, 벡터, 두 결과의 Java RRF를 지원한다. 모델은 텍스트 검색용 `gemini-embedding-001`, 768차원, 문서/질문 taskType 구분 및 정규화로 고정했다. 생성 모델과 독립이다.

검색은 특정 `symbol/asOf/days`의 준비된 원문 전체를 최대 2만 청크까지 색인한다. 초과하면 잘라 성공하지 않고 실패한다. 512개 최신 후보 제한은 없다. 하나의 불변 색인에 하나의 분석 범위를 담아 미래 문서의 BM25 통계·벡터 그래프 혼입을 피한다. 대규모 실시간 색인 방식은 아니며 시점/기간 변경 시 새 세대가 필요하다.

생성 요청의 범위는 색인 메타데이터와 정확히 같아야 한다. 완료·문서 수·원본 manifest 검사 후 쓰기를 차단한 세대만 읽는다. 작업 중 소스가 달라지면 완료되지 않는다. 중단된 세대의 자동 재개/삭제는 구현하지 않았으며 새로운 이름으로 재구축한다. 이름 변경은 기존 승인 데이터에 영향을 주지 않는다.

검색 응답의 본문은 사용하지 않는다. 청크 ID·해시를 MySQL과 대조하고 DB 원문을 모델에 전달한다. 오래된 후보가 하나라도 발견되면 세대 재구축을 요구한다. 생성 후에는 처음 전달한 근거와 DB를 다시 대조하여 초안·인용을 한 JDBC 트랜잭션으로 저장한다. 이 트랜잭션 안에서는 검색/임베딩/LLM을 호출하지 않는다.

## 격리 시험

Docker와 Java 21 환경에서 실행한다. `deploy/search/compose.yaml`은 **로컬/CI 전용**이며 인증이 꺼진 포트는 loopback에만 게시한다. 운영 Compose·SSM V1 해시 파일은 변경하지 않는다.

```sh
docker compose -p shockgraph-search-dev -f deploy/search/compose.yaml up -d --wait
OPENSEARCH_TEST_URL=http://localhost:19200 ./gradlew opensearchTest
```

기존 `test`는 외부 검색 서비스 없이 회귀 시험을 수행한다. 실제 검색 시험은 별도 Gradle task/PR workflow에서 반드시 실행하고 생략 0건을 요구한다. 합성 벡터를 사용하므로 CI에는 모델 키가 필요 없다.

## 실제 데이터 색인

승인된 ECR API 이미지를 비웹 작업으로 실행한다. 아래는 JAR 인수 예시이며 서버에서 소스를 빌드하는 명령이 아니다. DB 설정과 보호된 인증 환경을 가진 실행기에서 같은 인수를 Compose `run --rm --no-deps api`에 전달한다. 키를 인수 값에 넣지 않는다.

```text
--spring.main.web-application-type=none
--app.briefing.search.provider=opensearch
--app.briefing.search.endpoint=https://SEARCH_HOST
--app.briefing.search.index=sg-briefing-camt-20261201-v1
--app.briefing.search.mode=hybrid
--app.briefing.search.build=true
--app.briefing.search.symbol=CAMT
--app.briefing.search.as-of=2026-12-01T06:11:43.706831Z
--app.briefing.search.days=30
```

`GEMINI_API_KEY`는 hybrid/vector 색인·검색에만 필요하다. `OPENSEARCH_USERNAME`/`OPENSEARCH_PASSWORD`는 보호된 환경으로 공급한다. 현재 어댑터는 TLS 검증을 유지한 Basic 인증 또는 무인증 loopback 개발만 대상으로 한다. AWS IAM SigV4 서명은 미구현이므로 IAM 전용 관리형 엔드포인트에 그대로 연결된다고 가정하지 않는다. 관리형 배치 시 접근 방식과 최소 권한을 먼저 검증한다.

BM25만 검증할 때는 `mode=bm25`를 사용한다. 벡터 없는 세대를 hybrid/vector로 조회하면 실패한다. 벡터를 포함한 세대에서 BM25/vector/hybrid를 각각 평가할 수 있다.

생성은 별도 비웹 명령으로 같은 provider/endpoint/index/mode를 전달하고 `search.build`를 제거한다.

```text
--app.briefing.operator.action=generate
--app.briefing.operator.symbol=CAMT
--app.briefing.operator.query=매출과 이익 전망
--app.briefing.operator.as-of=2026-12-01T06:11:43.706831Z
--app.briefing.operator.lookback-days=30
```

기존 chat provider 설정도 필요하다. 생성 결과는 DRAFT이며 기존 inspect→원문 대조→정확한 해시 승인 절차를 사용한다. 공개 GET은 DB만 읽으므로 공개 API 컨테이너에 검색/임베딩 키를 추가할 필요가 없다. 7/30일 표시·사용자 저장 사본 정책도 유지한다.

## 운영 승격 전 남은 검증

1. 고정 SEC 질문/정답 세트로 LIKE·BM25·vector·hybrid 비교. RRF 점수를 답변 가능성 확률로 사용하지 않는다.
2. 실제 Gemini로 소량 임베딩/질문 인수, 오류·429 처리와 비용 측정. 단일 어댑터의 호출 간격은 1초이며 HTTP 429에만 60초 간격으로 최대 2회 재시도한다. 모델 키는 로그에 출력하지 않는다. 분산 사용량 제한이나 일일 할당량 확보를 대신하지 않는다.
3. 검색 서비스의 TLS/인증·메모리·스토리지·백업·세대 보존/삭제 정책 확정. 색인은 파생 데이터지만 임베딩 재생성 비용도 계산한다.
4. 읽기 자격증명과 색인 작성 권한 분리, 동시 실행·장애 복구 시험, ECR 코드 버전과 색인 호환성 기록. 첫 구현의 색인 메타데이터/CI 로그를 초안별 영속 검색 추적의 대체물로 주장하지 않는다.

OpenSearch 장애 시 LIKE로 자동 전환하지 않는다. 신규 생성은 실패하고 기존 승인 결과 조회는 유지한다. 현재 검증된 이전 색인/이미지로의 수동 복귀는 범위·모델·버전이 일치할 때만 수행한다.

## 로컬 개발 검증 (2026-12-02)

로컬 구현·시험 후 push하고 CI에서 재검증한다. 운영 키와 운영 DB는 이 검증에 사용하지 않는다. Ubuntu 안의 Docker가 준비된 경우 저장소에서 다음을 실행한다.

```sh
bash deploy/local/verify.sh
```

격리 Redis·OpenSearch 시작→고정 Java 21/Gradle 컨테이너 전체 시험·JAR→JUnit 실패/생략 0 확인→로컬 이미지 빌드 순서다. 로그는 `build/local-validation.log`, 마지막 성공 표시는 `LOCAL_VALIDATION_PASSED`다. 시작한 로컬 컨테이너/캐시는 재사용하며 볼륨을 삭제하지 않는다.

Windows에서 Docker CLI를 직접 사용할 수 있으면 Java 21을 선택한 PowerShell에서 `deploy/local/verify.ps1 -BuildImage`를 실행한다. Windows Java는 Ubuntu가 게시한 loopback 포트로도 시험할 수 있다.

`.gitattributes`는 gradlew/셸 스크립트를 LF로 고정한다. 기존 Windows 체크아웃의 CRLF는 첫 로컬 시험에서 실패 원인이었다. Gradle 실행 인수 파일은 OS 기본 인코딩과 맞추되 소스·시험 본문은 UTF-8로 고정한다. Mockito는 Java 21의 동적 attach 대신 시험 JVM 시작 시 agent로 로딩한다. 설정은 저장소에 포함되며 별도 사용자 PC 환경변수 수정이 필요 없다.
