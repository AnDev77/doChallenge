# 두 기업 초안 자동 갱신

2026-12-04. 자동 수집·작성과 자동 공개는 별개다. 기존 계획의 첫 두 콘텐츠 검토·공개 기준을 유지한다.

## 실행 구조

GitHub Actions `Structured insight review draft refresh`는 평일 UTC 04:00(한국 13:00), 운영 배포 성공 후, 수동 실행을 지원한다. 저장소 변수 `INSIGHT_REFRESH_ENABLED=true`와 별도 환경/역할을 설정하기 전 운영 job은 실행하지 않는다. 공개 API GET에서 모델을 호출하지 않는다.

고정 SSM `ShockGraph-RefreshInsightsV1`은 인수를 받지 않는다. 현재 healthy API가 사용하는 ECR digest와 revision label을 확인하고 같은 이미지의 Java 비웹 `--app.insight.refresh=true`만 실행한다. 서버 소스 빌드·수정이나 셸 인수 전달은 없다. 운영 배포 권한은 추가하지 않는다.

Java 순서:

1. CAMT·SPCX 각각 최근 90일의 최신 5개 공시와 지원 첨부를 수집하고 해당 기업의 청크만 준비 검사한다. 원문/파서 버전이 같으면 중복 저장하지 않는다. 수집/준비 오류는 해당 기업을 실패로 남기고 다른 기업을 시도하며, 작업 취소는 즉시 전파한다. 이 기업별 격리 보완의 실행 검증은 [후속 리뷰](../reviews/issuer-refresh-isolation-review.md)를 따른다.
2. 원문과 파싱 청크 무결성을 확인하고 최신 접수순으로 분기 연결 매출이 있는 지원 실적 문서를 선택한다. facts와 재무 신호가 모두 없는 자료만 별도 비재무 상태로 건너뛴다. 재무 태그/문구가 있지만 해석하지 못한 자료, 발행인 불일치와 파싱/원문 무결성 오류는 과거 자료로 숨기지 않고 해당 기업을 실패 처리한다. 판별은 보수적인 지원 규칙이며 모든 공시를 의미적으로 분류하지 않는다. [리뷰 반영 검증](../reviews/pr54-review-fixes-review.md)을 따른다.
3. 해당 문서의 등록된 불변 검색 세대를 재사용한다. 없을 때만 생성한다. 선택 시 기존 manifest·모델·문서 검사를 다시 적용한다.
4. 숫자 추출·사업/전망/위험 검색·Gemini 생성·검증·최대 한 번 형식 재작성·REVIEW 저장을 실행한다. 입력별 성공 초안은 재사용한다. 실패한 유료 호출은 예약 작업이 자동 재시도하지 않으며 기존 run 상태 확인 후 명시적 retry가 필요하다.
5. 한 기업 실패 후에도 다른 기업 처리를 시도한다. 하나라도 실행 실패하면 전체 작업도 실패한다. coverage finding 수가 남은 REVIEW는 승인 가능 판정이 아니다. 수치·기간·서술 의미를 검토하고 정확한 해시를 승인하는 절차는 기존 지침을 따른다.

전역 호스트 lock·고정 컨테이너 이름·기존 DB generation lease로 겹침을 제어한다. 768MiB/CPU1, JVM heap384MiB로 API와 분리한다. 초안·모델 응답·운영 키를 CI 로그에 출력하지 않고 서버의 700 디렉터리/600 파일에 남긴다. CI에는 문서/초안/snapshot ID·해시·finding 수만 전달한다. 제한시간 초과 시 기존 SSM/컨테이너 상태를 확인한 후 재실행한다.

## 최초 설정

로컬 검증 → push·PR/CI → 병합 → ECR 게시 → 기존 production-deploy를 통한 배포가 먼저다. 앱 이미지에 refresh runner가 없는데 스케줄을 켜지 않는다.

- `python3 -B deploy/insight_refresh/render_stack.py`의 CloudFormation을 `shockgraph-insight-refresh` 스택으로 설치한다. `InstanceId=i-00100b73b3175c390`. 별도 OIDC subject는 기존 repository ID 형태와 `environment:ec2-insight-refresh`에 한정한다.
- GitHub 환경 `ec2-insight-refresh`에 `AWS_INSIGHT_REFRESH_ROLE_ARN`, `EC2_INSTANCE_ID`, `AWS_INSIGHT_REFRESH_DOCUMENT_SHA256`를 설정한다. 문서 버전1의 실제 SHA256을 고정한다. IAM은 해당 문서/인스턴스 SendCommand와 region 한정 결과 조회만 허용한다.
- 기존 host `.env`, private `briefing.env`, 원문 디렉터리를 사용한다. 모델 키를 GitHub로 옮기지 않는다. 처음 수동 dispatch의 결과를 확인한 후 저장소 변수 `INSIGHT_REFRESH_ENABLED=true`로 예약/배포 연동을 활성화한다.
- 별도 역할 설치는 새로운 운영 실행 권한이므로 최종 권한 설정은 준비된 정책을 확인한 후 진행한다. 기존 배포 역할이나 legacy CAMT V1 문서를 확대하지 않는다.

## 검증 상태

신규 Java 선택/실패 격리/승인 미실행 5개와 기존 구조화 흐름 집중 시험·JAR 성공. 실제 OpenSearch 재사용 시험, 전체 로컬, 고정 SSM/로그 제한 Python 시험·CI와 신규 자동화의 AWS 설치/실행은 각각 후속 결과를 기록한다. 이전 PR53의 전체 로컬188/OpenSearch4 결과를 이 변경의 검증으로 바꿔 쓰지 않는다.

2026-12-04 17:12 KST 로컬 최종: Java193/OpenSearch4 모두 실패·오류·생략0, 자동화 인프라5개, JAR·Docker 및 LOCAL_VALIDATION_PASSED 확인. 로컬 manifest list sha256:21db741ae533ca90fc1b5a482d4e05c80d34e7c668260b94defff49d944ea52d. 원격 CI·새 자동화 SSM/OIDC 설치/예약 실행은 아직 미검증이다.

## 2026-12-07 선택·색인·표현 보충

위 과거 설명 중 비실적 판별은 현재 `NonResultsCurrentReport`를 함께 따른다. 확인된 사건성 8-K(금융리스/인사 등 제한된 Item 및 문맥)는 수집·보존하고 분기 실적 선택에서 건너뛴다. Item2.02 실적·미확인 재무 목적·지표/실적 기간 문맥·발행인/원문/파싱 오류는 계속 실패한다. 직접 생성의 필수 재무 facts는 유지한다.

새 원문 버전은 새 문서/manifest로 색인한다. 동일 모델·차원·정확한 텍스트의 기존 벡터만 등록된 동결 세대에서 재사용하며 새 텍스트는 생성한다. 질의 임베딩·Gemini 초안·공개 승인과 구분한다. 수치 검증 후 확인된 조사/반복 표현을 정리하는 정책은 structured-v6/source-bound-prose-v3다. [실제 실패와 검증](../reviews/current-report-and-embedding-reuse-review.md)을 따른다.

2026-12-07 14:10 KST 최종 로컬: Java237/실제 OpenSearch4 모두 실패·오류·생략0, 인프라6개·JAR·Docker·LOCAL_VALIDATION_PASSED. 보존 로그 work/tools/event-selection-vector-cache-final-validation-20261207.log. 로컬 manifest list sha256:5eea22a35e5de4c74bb0c68d9bdde221b5c2dc5162a9b5c428269b20ade39aab. 실제 엔진의 합성 벡터 자료에서 재사용14/신규0→재사용14/신규1, 재사용36/신규0→재사용36/신규1을 확인했다. 새 출처 ID/해시 반환도 확인했으며 실제 Gemini 비용/시간 결과와 구분한다. 원격 CI·새 운영 실행·정확한 콘텐츠 승인/공개·프론트 인수는 후속 기록한다.
