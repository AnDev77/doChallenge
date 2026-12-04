# 구조화 기업 인사이트 생성과 승인

2026-12-04 현재 지침. 기준은 [사용자 공개 계획](../camt-spcx-release-plan.md)과 [계획 대조표](../reviews/structured-insight-plan-gap-review.md)다. 기존 v1은 유지한다. 신규 v2는 원문에서 수치를 추출하고 기업·문서별로 등록한 불변 OpenSearch 세대에서 사업·전망·위험을 BM25+벡터/RRF로 검색한다. 생성 GET이나 LIKE fallback은 없다. 실제 두 콘텐츠의 생성·품질 검토·공개 인수는 아래 코드 시험과 별도다.

## 데이터와 생성 경계

`FinancialFactExtractor`는 iXBRL concept/context/entity/unit/scale/sign과 USD/주 분모를 읽는다. 미해석 dimension을 연결 실적으로 잘못 붙이지 않는다. SPCX는 명명된 재무·사업부·KPI 표의 헤더/기간/단위와 행·열 위치를 별도 해석한다. `FilingTable`이 rowspan/colspan·중첩 레이아웃을 처리한다. 숨김 facts와 미확인 값은 채우지 않으며 같은 문맥의 값이 충돌하면 중단한다. 사업부 영업이익과 연결 영업이익, 회사 보고 자본지출과 현금흐름표의 유형자산 취득 현금유출을 별도 지표로 보존한다.

CAMT는 본문에 명시된 매출/전년 동기, GAAP/non-GAAP 매출총이익·마진·영업이익·영업이익률·순이익·희석 EPS, 분기 영업현금흐름 및 다음 분기/연간 전망을 추출한다. 본문의 반올림 값 정책을 유지해 정밀 재무표 값과 섞어 계산하지 않는다. 전망은 GUIDANCE와 APPROXIMATE/GREATER_THAN 조건·대상 기간을 보존한다. SPCX의 회선 수는 service_lines, 월 ARPU는 USD_PER_MONTH, EPS는 USD_PER_SHARE로 구분한다. 새로운 서식이나 미해석 행은 추측하지 않고 중요 지표 누락 검사와 실제 원문 인수에서 확인할 대상이다. 필수 지표를 빼고 공개 합격으로 취급하지 않는다.

금액은 BigDecimal로 배율 정규화하고 원래 literal·원문 위치를 함께 유지한다. JSON은 decimal string과 unit/scale/period/basis/segment를 제공하며 브라우저가 금융 수치를 다시 계산하지 않는다. 비교는 같은 지표·회계 기준·사업부의 전년 같은 기간만 연결한다. 누적 현금흐름을 분기로 변환하지 않는다.

Gemini는 기존 `BriefingModel` 어댑터로 호출한다. 보고서 원문과 추출된 facts로 highlights/guidance/risks 세 영역을 작성한다. **표와 설명문·제목 모두 검증된 숫자를 표시한다.** Java의 numberCatalog는 원문 값·보고 기간·전년 동기 증감률·이익률 차이를 제공한다. 모델은 본문 안에 `{{value:f1}}`, `{{period:f1}}`, `{{yoy:f1:f2}}`, `{{pp:f3:f4}}`처럼 입력 카탈로그에 실제 있는 참조를 넣거나 display 문자열을 그대로 쓴다. Java가 문장 안의 참조를 최종 숫자로 바꾼 뒤 저장하므로 클라이언트는 완성된 설명을 받는다. 각 주장은 사용한 모든 factIds를 포함해야 한다. 핵심 실적에는 최신 분기 매출액이 본문에도 있어야 한다. 없는 fact, 잘못된 계산·기간·단위·부호, 중복 ID, 잘못된 JSON, 알려진 번역 오류는 저장하지 않는다. 원문 해시를 확인하고 호출 뒤 DB 메타데이터가 달라졌으면 저장하지 않는다. 모델 호출 중 DB 트랜잭션을 유지하지 않는다.

증감률은 같은 지표·단위·기간·회계 기준·사업부의 전년 동기 값만 비교한다. 이전 값이 양수이고 현재 값이 음수가 아닐 때 `(현재-이전)/이전×100`을 BigDecimal로 계산해 소수 첫째 자리 HALF_UP으로 표시한다. 원문 수치가 반올림된 경우의 재계산 결과이므로 회사가 발표한 성장률과 구분하고 '약'으로 설명한다. 이전 값이 0/음수이면 성장률을 만들지 않으며 부호 전환은 흑자/적자 전환으로 구분한다. 퍼센트 지표는 성장률 대신 현재-이전의 `%p`를 제공한다. 계산 카탈로그·정책 버전은 비공개 provenance, 표의 계산값·공식·원자료 IDs는 comparisons.change에 보존한다.

이 검사는 의미·번역·내용 충분성을 모두 증명하지 않는다. 올바른 fact ID를 인용해도 설명의 지표명·증가/감소 방향이 틀릴 수 있어 사람 검토가 필요하다. 자유 텍스트의 한글 수량 표현까지 모두 검증하지는 않는다. 모델이 보지 않은 외부 시세나 컨센서스는 제공하지 않는다.

## 실행

로컬 시험은 운영 키 없이 합성 SEC 형태 원문과 모델 응답을 사용한다. 실제 Gemini 호출은 운영 비밀값이 보관된 승인된 실행 환경에서 검증된 이미지로 별도 수행한다. 아래 옵션은 소스 빌드 명령이 아니라 실행 JAR/이미지에 전달하는 애플리케이션 인수다.

1. 기존 수집기로 원문을 저장하고 `rag_document`의 대상 ID를 확인한다. 기본 발행인은 CAMT와 SPCX다. 6-K/8-K는 SEC 목록의 같은 accession에서 실적 관련 EX-99 첨부를 함께 선택한다. 첫 자료의 발행인·문서·정정/최신 여부는 원문과 대조한다. 현재 parser는 jsoup-2/context-blocks-2이며 같은 raw도 새 parser 버전으로 재수집할 수 있다(V7). 이전 파싱 자료는 생성 전에 재수집한다. 10,000청크 예산 초과는 실패로 남기며 자르지 않는다.
2. 기존 Gemini 설정과 `BRIEFING_MAX_COMPLETION_TOKENS=4096` 등 응답 예산을 연결한다. 키는 출력하지 않는다.
3. 별도 비웹 실행에서 `--app.insight.operator.action=index --app.insight.operator.document-id=ID --app.insight.operator.as-of=UTC_INSTANT --app.insight.operator.days=365`로 세대를 구축한다. 기존 `--app.briefing.search.endpoint`와 Gemini 임베딩 설정을 사용한다. 출력 snapshot ID는 DB registry에 문서·종목·asOf/days·manifest와 함께 등록된다. 구축 중 실패한 세대는 재사용하지 않는다.
4. 비웹 생성: `--spring.main.web-application-type=none --app.insight.operator.action=generate --app.insight.operator.document-id=ID --app.insight.operator.snapshot-id=REGISTERED_ID`. 구형 briefing operator·ingestion·search.build를 같은 실행에 켜지 않는다. 입력별 snapshot을 선택하며 기존 전역 index 설정을 바꿔 끼우지 않는다.
4. 출력의 publicationId로 `--app.insight.operator.action=inspect --app.insight.operator.id=ID`. 표·기간·회계 기준·원문·설명·위험·중요 사실 누락을 대조한다. 현재 operator 결과는 검토 자료를 stdout에 내보내므로 공개 CI 로그에서 실행하지 않는다.
5. 검토한 본문 전체의 `contentSha256`으로 approve 실행: `--app.insight.operator.action=approve --app.insight.operator.id=ID --app.insight.operator.sha256=HASH --app.insight.operator.reviewer=REVIEWER --app.insight.operator.confirmation=APPROVE:ID:HASH`.

승인은 hash와 REVIEW 상태가 일치하고 reviewFindings의 필수 지표/설명/위험 누락이 없을 때만 성공한다. 원문 파일·파싱 청크·출처 메타데이터를 다시 확인한다. `reviewer` 문자열은 독립 인증이 아니며 호스트 접근 통제·감사 기록에 의존한다. 의미 정확성과 정보량은 사람 검토가 필요하다. 자동 승인·공개 쓰기 HTTP API는 없다.

V6의 generation_run은 원문/모델·정책/입력·snapshot 해시를 기준으로 동일 성공 입력의 기존 초안을 재사용한다. 채팅 모델 실행은 전역 lease로 한 writer만 허용하며, lease를 잃은 결과는 저장하지 않는다. 실패/중단 입력은 확인 후 `--app.insight.operator.retry=true`로 명시적으로 재실행한다. `action=run --app.insight.operator.input-sha256=HASH`로 상태·단계·횟수·시각을 확인한다. 형식 실패 시 재작성은 최대 한 번이고 공급자 오류에는 이 재작성을 추가하지 않는다. 색인 구축/검색 임베딩과 실제 모델 비용·지연·EC2 경합은 별도 운영 실측 대상이다. 운영 명령은 한 작업씩 수행한다.

`action=evaluate`에 document-id/snapshot-id와 `--app.insight.operator.evaluation-file=PATH`를 주면, 같은 불변 세대·문서·질문·수작업 relevance labels로 bm25/vector/hybrid의 Recall@K/nDCG@K/MRR을 출력한다. 입력은 id/split/query/k/relevance(chunk ID→0..3) 배열, 최대 50사례/1MB다. 정답 근거가 해당 문서·시점에 속하는지 검증한다. 합성 벡터의 연결 시험 점수를 실제 Gemini 검색 성능으로 보고하지 않는다.

## 공개 조회

- `GET /api/v2/instruments/CAMT/insights` 또는 SPCX: 최근 승인본 최대 20건. 현재 응답은 배열이며 pagination은 후속이다.
- `GET /api/v2/insights/{publicationId}`: 승인된 고정 본문. 미승인과 없는 ID는 같은 404다. 본문 hash가 다르면 정상 콘텐츠로 반환하지 않는다.
- 공개 조회·목록·승인은 모델을 재호출하지 않는다. 과거 보고서는 v1의 7/30일 조건에 따라 사라지지 않는다.
- 승인 시각·공개 시각·접수·수집 시각을 각각 제공한다. `action=withdraw`는 검토한 id/sha256/reason과 `confirmation=WITHDRAW:ID:HASH`가 필요하다. 철회본의 고정 GET은 WITHDRAWN 및 빈 본문을 반환하고 목록에서 제외한다. 브라우저 저장본은 상태를 재확인해 경고하며 로컬 사본을 원격 삭제하지 않는다.
- 허용된 웹 Origin만 CORS를 제공하고 공개 GET만 익명 허용한다. 응답은 `no-store`다.

`V5__structured_insights.sql`은 원문 FK를 갖는 신규 테이블만 추가한다. 기존 v1 테이블은 수정하지 않는다. 프론트 계약은 웹 PR #20의 `features/insights/contract.ts`를 기준으로 맞췄다. 실제 웹 production 경로/저장 연결은 별도 변경이다. 승인 후 공개되더라도 보고서의 최신성·원문 내용의 진실성·투자 성과를 보증하지 않는다.

## 이번 검증 범위

고정 엔지니어링 회귀 40사례는 수치16/내용 경계8/근거8/실패8, tuning24/holdout16 표기를 갖는다. 개발 중 확인한 회귀 그룹이며 독립적인 실제 모델 품질 홀드아웃 검증으로 주장하지 않는다. H2 통합은 생성→미공개→해시 승인→고정 조회·철회, 실패/중복·원문/청크 변조·모델 참조를 확인한다. 실제 OpenSearch 시험은 두 기업 registry/문서 필터/세 모드 평가 연결을 합성 벡터로 확인한다. 실제 SEC 원문 전체 파싱·Gemini 의미 품질·두 콘텐츠 공개 인수는 별도로 남아 있다. 조건과 최신 결과는 계획 대조표 및 Review.md에서 확인한다.

## 2026-12-04 실제 생성 실패 대응

기존 SSM 529cf2e1-5000-461a-9b0a-35a24dd08faa는 Unverified number or translation in prose로 거부됐다. 최초 응답이 파싱/검증에서 실패한 경우 고정된 거부 이유를 전달하고 새 답변을 한 번만 요청한다. 이전 답변은 근거로 넣거나 저장하지 않는다. 두 번째 응답도 같은 검증을 적용하며 실패하면 초안을 저장하지 않는다. 공급자/네트워크 실패는 이 재시도 대상이 아니다. 모델 호출은 최대 두 번이다. 초기 재시도 수정안의 숫자 전면 금지는 사용자 지적 후 철회했다. 현재 재작성 지침도 숫자를 유지하고 카탈로그 근거에 연결하도록 요구한다. 사람 승인 정책은 유지한다.

원문 읽기용 컨테이너는 기존 ubuntu 1000:1000의 디렉터리 700/파일 600을 유지하며 해당 UID/GID로 실행하고 원문을 읽기 전용 mount한다. 운영 파일 권한을 공개로 넓히지 않는다.
