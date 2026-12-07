# 자동 생성의 수치 표현·실패 진단 보완 — 2026-12-07

## 관찰과 변경

PR57 로컬237/OpenSearch4·CI10개 후 이미지 890279c6fc5f66caa598443422b53091281b0aa1f267a9407f2f9741678f0585의 배포47755701129가 성공했다. 실제 자동 실행47755801546은 CAMT 문서17의 REVIEW b89a159d-446c-463c-b0b2-feac3e44edc8/finding0을 저장했으나 SPCX 문서23은 VALIDATION에서 실패했다. 실제 벡터 재사용은280/신규0 및1336/신규7이었다. 전체 자동화 성공·공개 완료는 아니다.

기존 비공개 로그에도 세부 거부 사유가 없었다. 실패 상태·단계·입력을 조회한 뒤 비웹 운영자로 같은 동결 snapshot을 지정해 명시적 한 번 재시도했다. 첫 진단 명령은 필수 snapshot-id 미지정으로 모델 호출 전에 실패해 인자를 보완했다. 실제 모델 재시도도 `Number not grounded in referenced facts or verified calculation; use number catalog`로 거부됐다. 거부 답변 전체는 저장하지 않았으므로 구체 숫자나 문장을 추측해 원인이라고 쓰지 않는다.

- StructuredInsightService: 숫자와 기간을 본문/제목 모두 카탈로그 토큰으로 작성하게 지시한다. 서버가 실제 금액·성장률·기간을 렌더링하며 숫자 표시와 핵심 지표 요구사항은 유지한다. 정확한 기존 리터럴의 검증 허용도 유지한다. 생성 지시 변경은 structured-v7로 입력을 구분한다.
- InsightFailureDiagnostics: 알려진 검증 오류의 정확한 고정 문자열만 코드로 매핑한다. 임의 공급자 응답, 유사 접두문, 중첩 원인과 비밀값을 출력하지 않는다.
- 서비스·RefreshRunner: 문서/기업과 고정 코드만 비공개 운영 로그에 남긴다. 공개 CI로 전달하는 INSIGHT_REFRESH_V1 계약·권한·승인 경계는 바꾸지 않는다. 미확인 오류는 UNCLASSIFIED다.

## 시험과 미검증

고정 코드/알 수 없는 응답·접두문 위장·null/중첩 비밀값 차단과 실제 숫자 렌더링·공개 흐름의 생성 지시 회귀를 확인한다. 전체 Java/OpenSearch·JAR·Docker, CI 및 새 실제 생성 결과는 실행 후 별도로 기록한다. 이 변경만으로 모델의 다음 응답 성공을 보장하거나 기존 거부 원인을 정확한 문장 수준으로 알아냈다고 주장하지 않는다.

## Learner's High 대조

p.9~10의 필요한 필드 관측과 p.12의 실제 실패 재현에 연결한다. 운영 비밀값을 로그에 복사하지 않고 거부 유형과 단계부터 확인한다. p.13 금융 표시에서는 숫자 검증을 완화하는 대신 생성 형식을 명확히 한다. 실제 두 콘텐츠 승인·프론트 인수는 미완료다.

2026-12-07 14:40 KST 최종 로컬: Java239/실제 OpenSearch4 모두 실패·오류·생략0, 인프라6·JAR·Docker·LOCAL_VALIDATION_PASSED. 보존 로그 work/tools/numeric-generation-final-validation-20261207.log. 로컬 이미지 manifest list sha256:aa2ea8bb243fc8696cf8e85c75021666d18b2528442a9400ab7f19924ad4f8fe. 원격 CI·새 실제 생성·승인/프론트는 후속 검증한다.
