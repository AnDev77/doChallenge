# Java 승인 브리핑 공개 경로와 운영 점검 — 2026-12-01

목표는 Java에서 승인한 요약을 공개 웹까지 전달하고, 이전 Python 조회 의존성을 제거하는 것이다. 연구·예측은 첫 배포에서 제외한다.

## 구조와 변경 이유

- `BriefingController`는 `JavaBriefingPublication`만 호출한다. `BriefingGateway`와 내부 HTTP 토큰/주소 설정을 제거했다. 배포 환경의 오래된 provider 값으로 Python 경로를 다시 활성화할 수 없다.
- `InstrumentCatalog`는 CAMT의 Java 브리핑 지원을 표시한다. 지원 표시와 실제 승인 결과 존재는 구분한다. 승인 전 응답에는 본문이 없다.
- 공개 조회는 7일/30일만 허용한다. SEC 접수 시각으로 조회 기간을 제한하고 공개 GET에서는 수집·모델 호출·승인을 실행하지 않는다.
- `BriefingHttpIntegrationTest`는 과거 provider 설정이 남은 상황에서도 Java의 자료 부족 응답·CORS·쓰기 차단을 검사한다. `CamtBriefingFlowIntegrationTest`는 H2의 실제 저장/해시 승인/GET 경로를 실행하고 웹 파서용 합성 응답 파일을 만든다. 운영 데이터의 증거로 쓰지 않는다.
- `release-stack-quality.yml`은 Java 공개 클래스의 JAR 포함과 삭제한 게이트웨이의 부재를 검사한다. 합성 계약 응답을 artifact로 보관한다.

## 운영에서 확인한 사실

인스턴스 `i-00100b73b3175c390`의 API는 EC2에서 만든 `deploy-api` 이미지를 실행 중이었다. MySQL Flyway V1~V4가 적용됐지만 공시 문서·청크·초안은 모두 0건이다. 컨테이너와 서버 `deploy/.env`에 모델 키 및 SEC 수집용 User-Agent가 없다. 공개 카탈로그의 CAMT briefing=false와 GET의 pending 응답은 이전 기본 Python 경로와 일치한다.

ECR `shockgraph-java`, `shockgraph-production-release` 스택, `ShockGraph-DeployProductionV1` 문서는 존재한다. 확인 당시 ECR 이미지는 0개이며 GitHub 게시/배포 역할 변수·문서 해시는 등록되지 않았다. API/Web origin과 EC2 ID는 등록돼 있다.

## 배포 호환성

기존 고정 SSM v1은 Compose 파일의 해시를 검증한다. 이번 작업에서는 그 Compose 파일을 바꾸지 않는다. Compose의 `BRIEFING_PUBLIC_PROVIDER`는 이전 이미지 복귀 호환성을 위해 남아 있지만 새 Java 애플리케이션은 읽지 않는다. `.env.example`에서는 제거했다. 이 필드를 파일에서도 제거하려면 고정 SSM 문서와 허용 권한을 새 버전으로 검토해야 한다. Python 서비스 연결이나 토큰은 새 이미지에 없다.

운영 교체는 GitHub Actions 검사 이미지 → ECR digest → SSM API 컨테이너 교체로 수행한다. 서버 소스 빌드·DB 초기화는 하지 않는다. Python으로 작성된 배포 도구는 AWS/컨테이너 관리 도구이므로 삭제 대상인 Python 브리핑 서비스와 구분한다.

## 검증 상태와 남은 입력

코드 회귀·웹 파서 계약·이미지 게시·운영 교체의 결과는 실행 후 기록한다. 실제 SEC 원문 수집, 실제 모델 생성, 사람이 원문과 대조한 승인 결과의 공개 웹 인수는 아직 완료되지 않았다. 필요한 입력은 서버에 보관한 모델 키, 사용할 모델과 호출 한도, SEC 수집 연락처 설정이다. 비밀값을 채팅/로그/저장소에 넣지 않는다. 가짜 브리핑을 운영 DB에 넣어 완료로 표시하지 않는다.

## Learner's High 대조

DB/Storage p.6의 정합성 질문을 승인 해시와 공개 본문 일치에, 테스트·마이그레이션 p.12의 연결 검증을 Java 저장→승인→GET→웹 파서 계약과 digest 배포에 적용했다. Network p.7/MSA p.8에 대조했던 Python 게이트웨이는 제거했다. CI의 합성 검증과 운영의 실제 자료·모델·사람 검토는 별도로 기록한다. 변경 기록과 포트폴리오 근거는 각각 `docs/references/learners-high-development-log.md`, `docs/portfolio/java-rag-briefing-evidence.md`에 갱신한다.

## 실행 결과 보충

- Java 전체 105건은 실패/오류/생략 0이며 실제 Redis와 JAR 검사를 포함한다. 배포 도구 59건, 격리 컨테이너, Blue/Green 전환/복귀 검사도 통과했다. 초기 HTTP 보안 시험이 RAG 테이블을 만들지 않는 integration 프로필의 실제 저장소를 조회해 실패했다. 해당 보안 시험은 저장 계층을 모의하고 실제 저장/승인 정합성은 별도 H2 흐름 시험으로 확인하도록 수정했다.
- Java 승인 HTTP 시험이 만든 합성 응답 artifact를 웹의 실제 parseBriefing에 통과시켰다. 공개 웹 빌드의 데스크톱(1440)/모바일(390)에서 합성 응답의 요약, SEC 링크, 저장 사본의 새로고침 후 보존을 확인했다. 실제 모델 호출이나 운영 승인 데이터 검증으로 계산하지 않는다.
- 병합 소스 `227f6def19bf080ce78525c161fd2aae196e5859`의 검사 이미지를 ECR digest `sha256:382f1d84280d9b26a606438ef425a79a023a8e178d389c11a8b17c13b6956330`로 게시하고 운영 API를 교체했다. [게시 실행](https://github.com/AnDev77/doChallenge/actions/runs/46583459823), [배포 실행](https://github.com/AnDev77/doChallenge/actions/runs/46583915290)이 성공했다. MySQL/Redis 컨테이너 ID/시작 시각은 보존됐다. DB 백업은 만들었으나 복원 시험은 하지 않았다.
- 첫 외부 검사는 443의 단일 IP 제한으로 실패했다. 사용자 승인 후 보안 그룹의 TCP 443만 전체 IPv4에 허용하고 동일 인수를 재실행해 성공했다. SSH/DB/Redis 규칙은 바꾸지 않았다. 외부 HTTPS/QQQ/SPY JSON/CORS/쓰기 사전 요청을 확인했다. 실제 웹→Java 연결은 두 화면에서 CAMT의 자료 부족 안내까지 확인했으며 네트워크 대체를 사용하지 않았다.
- Gemini 사용을 선택했다. 운영자 전용 `/home/ubuntu/.config/shockgraph/briefing.env`를 ubuntu/600 권한으로 준비했다. 키/SEC 연락처 입력, 실공시 수집, 실제 모델 생성, 사람의 원문 대조 승인과 ready 본문 인수는 남아 있다.