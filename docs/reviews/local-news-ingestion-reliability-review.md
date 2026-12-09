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
