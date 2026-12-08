# 뉴스 요약·등락 근거·승인 공개 연결 리뷰

2026-12-08 KST. 원본 명세 §3.1/4/7과 12/11 공개 목표를 구현한다. 별도 [뉴스 수집 후속 계획](../daily/news-ingestion-follow-up-plan.md)은 오늘 받은 증분 수집·영속 색인 명세와 현재 구현을 대조한 계획이며 이번 기능의 완료 목록으로 섞지 않는다.

## 구조·변경 이유

`daily/VerifiedNewsCapture`는 저장한 공급자 응답을 재파싱해 manifest를 검증한다. `DailyStore`, V8은 불변 입력·기사 원본/청크·시세·관측 이력과 결과를 저장한다. `NewsEvidenceStore`는 뉴스 전용 시점/원본 검증을 맡고 `EvidenceSourceStore` 인터페이스를 통해 기존 OpenSearch BM25/vector/RRF 엔진을 재사용한다. SEC 인덱스를 수정하거나 뉴스를 SEC 문서로 위장하지 않는다. `OpenSearchDailyEvidenceSource`는 세 주제 뉴스와 해당 시점 이전 승인 공시 배경을 분리한다.

`DailyNumberCatalog`는 BigDecimal 시장 사실과 실제 출처의 숫자 span을 제공한다. 숫자를 생략하는 대신 선언한 fact/evidence의 토큰을 서버가 실제 표현으로 렌더링한다. 통화 백만 단위의 scale/값/원문 표시도 구별한다. 모든 숫자를 회계 지표 의미까지 자동 판정했다는 뜻은 아니다.

`DailyBriefingService`는 뉴스/가격 배경/옛 공시 배경/위험/미확인 다섯 섹션을 만든다. 원문 substring 인용·숫자 연결·장후 뉴스의 앞선 정규장 원인 사용 차단·관측 가격과 가능한 해석을 검사한다. 시세가 누락돼도 뉴스는 PARTIAL로 생성하고 등락은 추정하지 않는다. 입력/정책/모델/사용 설정 reference가 같은 경우 결과를 재사용한다. 외부 호출은 DB 트랜잭션 밖, 생성 동시 소유권과 실패 후 명시 재시도를 둔다. 동일 기사 입력이라도 사용 설정 reference가 바뀌면 이전 생성 결과를 조용히 재사용하지 않는다.

`DailyOperator`의 검토/해시 확인 승인/철회와 `DailyBriefingController` 공개 GET을 분리했다. HTTP로 생성·승인하지 않는다. 공개 읽기는 모델/공급자 키 없이 승인 DB 행과 해시를 읽고 유료 모델을 호출하지 않는다. 새 원본 입력·다음 공식 완료 거래일은 STALE로 구분하며 고정 공개본은 별도다. `AuthRateLimitConfig`의 명시 CORS와 SecurityConfig에 두 GET 경로를 연결했다.

`SpringAiBriefingModel`은 한 번에 한 유료 호출, 제한된 대기·취소·계속 실행 중일 때 MODEL_BUSY로 추가 호출을 막는다. 실제 제공자 장애를 시험 없이 해결했다고 표현하지 않는다.

`deploy/daily_refresh`는 현재 건강한 API의 ECR digest만 사용한다. GitHub의 동일 이미지 collector→비공개 R2 archive→고정 SSM import/generate다. 임의 shell/배포/승인 권한은 없다. 768MiB/CPU1 worker는 기존 공시 batch와 같은 lock으로 직렬화하고 개별 생성600초, 5종목 총 import/생성 최대3900초, SSM4200초, poll4350초, GitHub110분/역할120분으로 제한한다. 한 종목 오류는 전체 실행을 실패시키며 앞서 완료된 원본/초안은 유지하고 동일 입력 재실행에 재사용한다. 영속 큐 기반 종목별 독립 복구는 후속 계획에 있다.

## 오류·검증·남은 범위

개발 중 CLI 인수 개수(11/12), 공개 GET의 명시 CORS 누락, 시세 누락 시 뉴스까지 차단, 정책 reference 없는 재사용 가능성을 수정했다. 마지막 로컬 결과와 CI/실제 배포는 아래 실행 기록에 분리한다. H2 시험을 실제 MySQL 동시 claim 검증으로 부르지 않는다. 실제 OpenSearch 시험의 벡터는 합성이며 실제 Gemini 품질/Recall/nDCG 성과가 아니다.

공개 payload는 인용 발췌를 제한하고 원문 전문은 비공개 원본 저장소에 남긴다. 형식·해시·숫자·시점 검증은 문장 의미 함의의 완전한 자동 증명이 아니므로 정확한 콘텐츠 검토/승인은 유지한다. 실제 공급자 호출·뉴스 요약 승인·사용자 공개·운영 예약 성공은 아직 인수 전이다. 새 IAM/고정 문서는 코드만 작성했고 적용하지 않았다. 공시 CAMT 기존 REVIEW/SPCX 실패와 뉴스 새 기능의 상태도 별도로 기록한다.

## Learner's High 대조

p.6: 불변 원본/관측 이력과 트랜잭션 정합성, p.9~10: 고정 실패 코드·수집/모델 결과 구분, p.12: 변조·시점·CORS·실제 검색 회귀, p.13: 검증된 숫자·근거와 사람 검토를 적용했다. 원본이 이 뉴스 RAG를 제안했다는 귀속은 하지 않는다. 계획의 MySQL lease/outbox는 아직 적용 근거가 아니다. 대조표·개발 기록·포트폴리오는 별도 갱신한다.

## 사용자 확인 동선

회사 상세의 오늘 소식→실제 종가/등락/거래량 기준→새 뉴스와 과거 공시 배경→인용 출처/시각→고정 링크→보관함→철회 재확인을 점검한다. 미승인 데이터는 공개 응답에 나타나면 안 된다. 수집 후 AI 실패 시 원본은 남고 공개본으로 바뀌면 안 된다.

## 최종 로컬 검증 — 2026-12-08

표준 deploy/local/verify.sh에서 Java291개·실제 OpenSearch5개 모두 실패/오류/생략0, 격리 Redis, 인프라11개, 실행 JAR·Docker·LOCAL_VALIDATION_PASSED를 확인했다. 로그 daily-news-final-validation-20261208.log(작업 공간 비공개 로그), 로컬 manifest list sha256:70ee7aa3967d65d06bc6ed68b144a05fc7f3d733d51b4b3817725559f9024c36. 이는 ECR 배포 digest가 아니다. 합성 Java 공개 응답 export를 실제 웹 Zod 계약에 통과시키는 별도 교차 검증도 수행한다. 원격 CI·실제 유료 모델/사용자 공개는 별도다.
