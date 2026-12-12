# 로컬 뉴스 수집의 HTTP 제한·실제 MySQL 검증

2026-12-09 KST. 사용자는 GitHub 접근 문제와 무관하게 로컬 개발을 계속하도록 결정했다. 기존 하루 뉴스 공개 연결 코드는 유지하며 [후속 수집 설계](../daily/news-ingestion-follow-up-plan.md)의 HTTP 본문 제한·실제 MySQL 시험부터 진행한다. 원격 게시/CI/배포는 이번 실행 범위가 아니다.

## 변경 구조와 이유

`AlpacaHttpGateway`는 재사용 HttpClient의 전체 응답 완료를 기다리며 header와 body를 합친40초 제한을 적용한다. 이전 ofInputStream은 header 수신 뒤 본문이 느려지면 request timeout만으로 종료를 보장하지 못했다. 새 subscriber는 실제 누적 바이트2MB를 제한하고 Content-Length가 없는 chunked 응답도 검사한다. JSON/UTF-8 미디어 유형·성공 코드·응답 크기를 확인하고 취소/인터럽트 때 요청을 취소한다. 오류에는 허용한 고정 코드만 남긴다. AlpacaDataClient의 기존 고정 HTTPS host/redirect 금지/키 비노출 경계는 유지한다.

`DailyStore.persist`는 중복 키/DB 잠금 경쟁에 한해서 최대3회, 매번 rollback 후 새 트랜잭션에서 다시 확인한다. 일반 데이터 오류를 무조건 재시도하지 않으며 공급자/임베딩/모델 호출을 재시도 경로에 넣지 않는다. MySQL 실제 시험에서 동시4개 import 중 DuplicateKeyException이 발생한 것이 수정 근거다. 이 변경은 checkpoint/색인 job의 exactly-once 또는 전체 다중 worker 복구를 구현했다는 뜻이 아니다.

`DailyMySqlIntegrationTest`, Gradle mysqlTest와 deploy/local/compose.yaml에 격리 MySQL8.4를 추가했다. 주소는 loopback13306, DB shockgraph_local_verify, 권한은 해당 DB 로컬 시험 사용자다. 운영 주소/키/DB는 사용하지 않는다. 시험은 정확한 JDBC URL과 DB명을 확인한 뒤 전용 시험 DB의 합성 Daily 행만 정리한다. 기존 SEC 표나 DB/볼륨을 삭제하지 않는다. 표준 verify.sh는 test/mysqlTest/opensearchTest를 모두 실행하고 XML의 실패/생략0을 검사한다.

## 실제 시험과 오류

- HTTP 로컬 mock server7개: 정상JSON, 미디어 유형 오류, 403 본문 미노출, 선언 크기 초과, chunked 크기 초과, header 이후 느린 body, 인터럽트 보존/취소. 초기 집중 시험7개 통과.
- 실제 MySQL 최초3개 중2실패: 동시 수집의 중복 키 오류와 시험용 trigger의 SUPER/binlog 권한 요구. 성공한 승인/조회 흐름과 실패를 구분했다.
- DB 설정을 느슨하게 바꾸지 않고 일시 CHECK 제약으로 쓰기 실패를 주입하도록 시험을 수정했다. finally에서 CHECK만 제거한다. 중간 chunk 저장 실패가 입력/시세/기사/관측 전체를 rollback하는지 확인한다.
- 최종 MySQL 및 전체 로컬/JAR/Docker 결과는 실행 후 아래에 기록한다. 기존 GitHub CI·실제 Alpaca·Gemini·사용자 공개 성공과 혼동하지 않는다.

## 경계·남은 작업

quota 공유/429 Retry-After·backoff/jitter, checkpoint/CAS, 페이지 저장+영속 index job, claim/lease 회수·비동기 worker, 읽기 전용 검색 상태는 후속 계획에 남는다. 이번 실제 MySQL 검증은 V8 입력·생성·승인·동시 import·rollback 범위이며 미구현 job claim을 검증했다고 쓰지 않는다.

## Learner's High 대조

p.6: 짧은 트랜잭션 rollback과 실제 저장 정합성, p.9~10: 고정 HTTP 오류·본문 예산과 상태 분리, p.12: 느린 본문/인터럽트/실제 MySQL 경쟁·실패 주입, p.13: 공급자/모델 외부 비용을 DB 재시도에 넣지 않는 경계다. 포트폴리오에는 실제 통과한 시험 범위만 기록한다.

## 최종 로컬 결과 — 2026-12-09

표준 deploy/local/verify.sh에서 Java298개·실제 MySQL3개·실제 OpenSearch5개가 모두 실패/오류/생략0. 인프라11개·격리 Redis·실행 JAR·Docker와 LOCAL_VALIDATION_PASSED 확인. 보존 로그는 작업 공간 work/tools/local-news-reliability-final-20261209.log다. 로컬 이미지 manifest list sha256:dcc9a5eb227b148db666d7f5a77d2d3d42135792b9fa5b8d077e92e1eed874b6이며 ECR 운영 배포 digest가 아니다. 새 원격 CI/게시/Actions/운영 배포·실제 제공자 호출은 수행하지 않았다. 웹/AI 소스 로직은 변경하지 않았고 로컬 개발 원칙 문서만 각각 로컬 commit했다.

## 2026-12-12 PR #62 통합·재검증

기존 PR62 d413026과 후속 브랜치의 선행48f64c7의 트리가 같음을 확인하고 안정성 커밋5c19efd만 가져왔다. checkpoint/CAS·영속 색인 작업·증분 요약 커밋은 포함하지 않았다. 기존 코드·검증을 PR62로 이어가는 작업이며 12월9일의 로컬 전용 범위/로그는 당시 기록으로 보존한다.

추가 변경: deploy/local/verify.ps1은 mysqlTest를 누락하지 않고 Docker context를 인자로 선택하며, 세 작업의 실행 수·실패·생략을 검사한다. 매번 재실행하여 환경 변수가 달라져도 이전 성공 결과를 재사용하지 않는다. `-UseContainer`는 같은 주소의 격리 서비스에 Linux Java21로 연결한다. 운영 비밀값을 넘기지 않으며 종료 때 세 시험 환경 변수를 복원한다. README에 두 경로와 이 PC에서 확인된 차이를 기록했다. .github/workflows/news-ingestion-quality.yml은 실제 로컬 HTTP7개·MySQL3개를 실행하고 XML 증거를 보존한다. 환경이 없을 때 성공이나 생략으로 처리하지 않는다.

이번 PC의 최초 Windows 전체 시험은298개 중1실패였다. 실패는 HTTP 서버를 만들 때 `SocketException: Bad address: listen`이며 정리 단계의 null 참조가 추가로 붙었다. 정리 코드를 null 안전하게 보완했고 HTTP7개 재실행은 통과했다. 실제 MySQL3개 중1개에서도 `Bad address: connect`가 발생했다. 두 실패를 코드 수정의 성공이나 MySQL 인수 성공으로 대체하지 않는다. Docker host network에서는 동일 MySQL13306 연결을 확인했다.

Windows Python3.8의 배포 검사는 지원되지 않는 문법/기능과 POSIX 파일 권한 차이로 실패했다. Python3.12 Linux 컨테이너에서 재검증했으며, read-only 소스에 py_compile이 캐시를 쓰려던 문제는 PYTHONPYCACHEPREFIX=/tmp/pycache로 격리했다. 최종70개 모두 통과했고 실제 AWS 호출은 없다. 로컬 실행 이미지 빌드도 통과했다. Linux Java 전체·실제 데이터 시험과 원격 CI는 아래 최종 결과에 별도 기록한다.

Learner's High p.12: 동일 시험의 환경 차이를 재현하고 실패 원인·최종 판정 경로를 분리했다. p.9~10: 작업 기동/시험 실행/원격 검사/운영 공개를 구분했다. 기능 범위는 HTTP·V8 저장·승인·동시 수집의 안정성이며 실제 Alpaca/Gemini·정기 운영·승인 공개 인수는 남는다.

### 현재 PC의 최종 Linux 결과

Windows 폴더에서 직접 빌드하던 Linux 시험의 스레드 덤프에서 클래스 로딩 중 UnixFileSystem.getBooleanAttributes0의 파일 조회를 확인했다. 이 실행은 중단하고 container-verify.sh를 추가했다. PowerShell이 Gradle 설정/wrapper/src만 tar로 묶고 Linux 임시 파일 시스템에서 컴파일·시험한다. 종료 전에 XML/HTML·JAR·합성 계약 결과를 복사하며 Gradle 실패 코드는 유지한다. 호스트 키·.env·Git 이력은 묶지 않는다. 기존 캐시 준비 방식의 잠금 파일 복사 오류와 준비 지연은 최종 시험 경로에서 제외했다.

deploy/local/verify.ps1 -UseContainer의 Linux Java21.0.13.1/Gradle8.5 실행에서 Java298·MySQL3·OpenSearch5가 실패/오류/생략0으로 통과했다. 실제 Redis 포함, 실행 JAR 성공. Gradle 구간은2분59초이며 준비/결과 복사/이미지 빌드 시간과 구분한다. 이전 실행은 환경·캐시 조건이 달라 정량 성능 개선 비율이나 운영 처리량 근거로 쓰지 않는다. 전체 배포 구성70개도 Linux Python3.12에서 통과했다. 최종 로그는 build/final-validation-20261212.log와 build/infra-linux-validation-20261212.log다. 원격 CI·운영 인수는 이 로컬 결과와 별도다.

동일 PowerShell 실행의 -BuildImage도 성공했다. 실제 Redis11개(전체298개에 포함)의 실행·생략0을 XML에서 확인했다. 최종 로컬 이미지 ID는 sha256:d59657dee9f6c1e23bd2dc08e8126c8f71f56c152d43900cc4f3bb61cc0834bd이며 ECR 운영 digest가 아니다. 신규 PR 자동 검사 결과는 GitHub의 해당 head checks를 기준으로 확인하며, 이 로컬 검증 성공을 운영 배포/실자료 공개로 표시하지 않는다.

### 원격 검사에서 발견한 포트 충돌

d34cd74의 원격 검사10개 중9개는 성공했다. Blue/Green의 normal 시나리오도 통과했지만 rollback 시나리오는 프록시 기동 중 호스트443 바인딩 충돌로 실패했다(run48960989637/job150589900577). 두 API는 healthy였고 전환/실패 주입 단계 이전 오류였으므로 롤백 검증 성공으로 세지 않았다.

시험 전용 compose.bluegreen.smoke.yaml에서 nginx 포트를 !override로 loopback18080/18443에 교체했다. 병합 후80/443이 함께 남지 않는지 실제 Docker compose config 결과로 확인했다. bluegreen.py는 SHOCKGRAPH_BLUEGREEN_PUBLIC_BASE를 공개 smoke 주소로 전달하며 기본값은 https://localhost다. CI의 ACME 검사·승인 실패 주입·복귀 후 조회를 같은18443 주소에 연결했다. standby8444와 target별 watchlist 검증은 회귀 시험으로 확인했다. 운영 Compose의 포트 정의는 수정하지 않았다.

Linux Python3.12 배포 구성71개가 통과했다. 이 변경은 확인된 CI 기동 충돌을 격리하는 작업이며 운영 장애 주입은 수행하지 않았다. 전환·자동 복귀의 실제 성공 여부는 후속 head의 원격 runtime 검사로 판정한다. Java 소스·검증된 JAR/이미지 입력은 이 추가 수정에서 바뀌지 않았다.
