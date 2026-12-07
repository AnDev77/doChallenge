# 자동 갱신 SSM 변수 해석 오류 — 2026-12-07

PR54 병합 후 새 자동화 스택 설치에서 SSM이 Docker inspect의 Go template `{{end}}`를 선언되지 않은 문서 변수로 해석해 CREATE_FAILED가 발생했다. CloudFormation validate-template와 기존 모의 계약 시험은 SSM의 실제 변수 해석을 실행하지 않아 이를 발견하지 못했다. 초기 스택 실패를 자동화 설치 성공으로 세지 않는다.

`deploy/insight_refresh/render_document.py`만 고정 helper의 전달 형식을 변경했다. 검토한 `run.py`를 줄바꿈 정규화 후 base64로 포함하고 고정 Python 진입점에서 동일 바이트를 컴파일/실행한다. 외부 코드나 사용자 인수를 받지 않고 호스트의 가변 helper를 읽지 않는다. 기존 실행 로직·고정 이미지·대상 인스턴스·IAM/SSM 권한·승인 금지 조건은 유지한다.

`deploy/test_insight_refresh.py`에 렌더링된 명령에 이중 중괄호가 없고, 포함한 payload를 복원하면 검토한 원본 helper와 정확히 같으며 Python 구문이 유효한지 확인하는 회귀를 추가했다. 로컬 계약6개 실패/오류0. Java 소스와 Docker 입력은 PR54의 전체 Java213/OpenSearch4/JAR/Docker 검증에서 바뀌지 않았다. 새로운 CI·AWS 문서 생성과 실제 자동 실행 결과는 따로 확인한다.

실패한 초기 스택은 감사 기록으로 보존하고, 수정한 스택은 별도 `shockgraph-insight-refresh-v1` 이름으로 설치한다. 대상 명령과 권한 범위를 넓히지 않는다. 첫 두 콘텐츠의 정확한 내용 검토/승인은 기존 계획대로 유지한다.

Learner's High 대조: p.12에서 모의 템플릿 검증과 실제 서비스 검증을 구분하고 SSM의 실제 실패를 고정 회귀로 남겼다. p.6/13의 새 DB/모델 설계 적용은 없으며, 실제 운영 자동화 성공은 실행 전까지 미검증이다.
