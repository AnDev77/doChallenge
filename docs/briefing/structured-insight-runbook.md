# 구조화 기업 인사이트 생성과 승인

2026-12-03. 기존 v1 브리핑은 유지하고 신규 v2 상세 계약을 추가한다. 이번 경로는 원문 버전을 지정하는 공시 단건 분석이다. 기존 OpenSearch 검색 경로를 제거하거나 LIKE로 대체하지 않는다. 단건 재무 facts는 원문에서 직접 추출하며, 여러 문서 검색·사업부별 사용자 정의 지표·수치 전망 추출은 후속 범위다.

## 데이터와 생성 경계

`FinancialFactExtractor`는 iXBRL의 명시적 concept/context/entity/unit/scale/sign을 읽는다. USD 연결 실적의 지원된 표준 concept만 처리한다. dimension이 있는 사업부, 지원하지 않는 숫자 형식, EPS의 분모 단위는 현재 제외한다. 숨김 facts는 제외하며 동일 지표·기간에서 값이 충돌하면 중단한다. 제공하지 않는 지표를 0으로 만들지 않는다.

태그 없는 CAMT는 기간·million USD가 명시된 실적 문장을 제한적으로 해석한다. 현재 매출/전년동기, GAAP/non-GAAP 매출총이익률·영업이익, 분기 영업현금흐름을 지원한다. 일반 HTML 표의 열을 추측해 값을 채우지 않는다. 두 adapter의 지원 범위는 전체 공시의 모든 지표와 다르다.

금액은 BigDecimal로 배율 정규화하고 원래 literal·원문 위치를 함께 유지한다. JSON은 decimal string과 unit/scale/period/basis/segment를 제공하며 브라우저가 금융 수치를 다시 계산하지 않는다. 비교는 같은 지표·회계 기준·사업부의 전년 같은 기간만 연결한다. 누적 현금흐름을 분기로 변환하지 않는다.

Gemini는 기존 `BriefingModel` 어댑터로 호출한다. 보고서 원문과 추출된 facts로 highlights/guidance/risks 세 영역을 작성한다. 본문 숫자는 fact ID로 참조하고 표에 서버 값을 표시한다. 없는 fact, 중복 ID, 잘못된 JSON, 수치가 직접 들어간 설명, 알려진 번역 오류는 저장하지 않는다. 원문 해시를 확인하고 호출 뒤 DB 메타데이터가 달라졌으면 저장하지 않는다. 모델 호출 중 DB 트랜잭션을 유지하지 않는다.

이 검사는 의미·번역·내용 충분성을 모두 증명하지 않는다. 올바른 fact ID를 인용해도 설명이 틀릴 수 있어 사람 검토가 필요하다. 자유 텍스트에 숫자 글자가 없다는 사실도 모든 수량 표현이 검증됐다는 뜻은 아니다. 모델이 보지 않은 외부 시세나 컨센서스는 제공하지 않는다.

## 실행

로컬 시험은 운영 키 없이 합성 SEC 형태 원문과 모델 응답을 사용한다. 실제 Gemini 호출은 운영 비밀값이 보관된 승인된 실행 환경에서 검증된 이미지로 별도 수행한다. 아래 옵션은 소스 빌드 명령이 아니라 실행 JAR/이미지에 전달하는 애플리케이션 인수다.

1. 기존 수집기로 원문을 저장하고 `rag_document`의 대상 ID를 확인한다. 첫 자료의 발행인·문서·정정 여부·최근 실적 여부를 대조한다. SPCX 수집은 별도 발행인 설정(CIK 0001181412, 10-Q/10-K/8-K와 정정 형태)이 필요하며 카탈로그 표시만으로 수집 지원이 되지 않는다.
2. 기존 Gemini 설정과 `BRIEFING_MAX_COMPLETION_TOKENS=4096` 등 응답 예산을 연결한다. 키는 출력하지 않는다.
3. 비웹 실행: `--spring.main.web-application-type=none --app.insight.operator.action=generate --app.insight.operator.document-id=ID`. 구형 briefing operator와 ingestion run-once를 같은 실행에 켜지 않는다.
4. 출력의 publicationId로 `--app.insight.operator.action=inspect --app.insight.operator.id=ID`. 표·기간·회계 기준·원문·설명·위험·중요 사실 누락을 대조한다. 현재 operator 결과는 검토 자료를 stdout에 내보내므로 공개 CI 로그에서 실행하지 않는다.
5. 검토한 본문 전체의 `contentSha256`으로 approve 실행: `--app.insight.operator.action=approve --app.insight.operator.id=ID --app.insight.operator.sha256=HASH --app.insight.operator.reviewer=REVIEWER --app.insight.operator.confirmation=APPROVE:ID:HASH`.

승인은 hash와 REVIEW 상태가 일치할 때만 성공한다. 승인 시 원문 파일과 DB의 출처 메타데이터를 다시 확인한다. `reviewer` 문자열은 독립 인증이 아니며 실행 호스트의 접근 통제·감사 기록에 의존한다. 자동 승인·공개 쓰기 HTTP API는 없다. 현재 재생성마다 새 ID를 만들며 동시 생성 중복 제거·모델 비용 상한과 영속 job은 후속이다. 운영 실행은 한 작업씩 진행한다.

## 공개 조회

- `GET /api/v2/instruments/CAMT/insights` 또는 SPCX: 최근 승인본 최대 20건. 현재 응답은 배열이며 pagination은 후속이다.
- `GET /api/v2/insights/{publicationId}`: 승인된 고정 본문. 미승인과 없는 ID는 같은 404다. 본문 hash가 다르면 정상 콘텐츠로 반환하지 않는다.
- 공개 조회·목록·승인은 모델을 재호출하지 않는다. 과거 보고서는 v1의 7/30일 조건에 따라 사라지지 않는다.
- 허용된 웹 Origin만 CORS를 제공하고 공개 GET만 익명 허용한다. 응답은 `no-store`다.

`V5__structured_insights.sql`은 원문 FK를 갖는 신규 테이블만 추가한다. 기존 v1 테이블은 수정하지 않는다. 프론트 계약은 웹 PR #20의 `features/insights/contract.ts`를 기준으로 맞췄다. 실제 웹 production 경로/저장 연결은 별도 변경이다. 승인 후 공개되더라도 보고서의 최신성·원문 내용의 진실성·투자 성과를 보증하지 않는다.

## 이번 검증 범위

단위 시험은 합성 iXBRL/CAMT 문장에서 값·기간·배율·회계 기준을 확인하고 발행인 불일치·사업부 오분류·unsupported format을 거부한다. H2 통합은 두 발행인에서 생성 → 미승인 404 → 해시 승인 → 고정 공개 조회, 중복 승인·본문/원문 변조·잘못된 모델 참조를 검증한다. HTTP 통합은 실제 보안/CORS 설정을 검사한다. 이는 실제 SEC 전체 문서나 실제 Gemini 출력의 품질 평가가 아니다.
