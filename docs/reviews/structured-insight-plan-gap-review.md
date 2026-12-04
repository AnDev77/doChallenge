# CAMT·SPCX 공개 계획과 구현 대조 — 2026-12-04

기준 계획: 사용자 제공 shockgraph-us-fintech-priority-spec.md 및 2026-12-03 shockgraph-camt-spcx-release-plan.md. 사용자 최신 지시: 범위를 임의 축소하지 않고 누락 수정, 로컬 검증 후 push·CI. 첫 공개 P0와 이후 에이전트 확장 단계를 그대로 유지한다. 이 문서의 미완료 항목은 범위 제외가 아니다.

시작 기준: Java main d551997d(#52), 웹 main 5c69c6d 및 미병합 #21(a60a479b, CI 성공). Java 미커밋 수치 표시/재작성 변경을 검토해 포함한다. deploy/candidate/*.sh 두 파일·gradlew, 웹 AGENTS.md의 기존 변경은 보존하고 이번 커밋에서 제외한다.

| ID / 계획 위치 | 요구사항 | 시작 시 구현·누락 | 수정과 완료 증거 |
|---|---|---|---|
| G01 / §4,6B-C | 검증된 원문 수치·기간·증감률을 본문과 표에 표시 | 표만 표시, 본문 전면 금지 | 수치 참조/계산/렌더링 회귀 + 실제 공개 문자열 검증 필요 |
| G02 / §4 CAMT | 매출·GAAP/non-GAAP 수익성·순이익·EPS·현금흐름·수치 전망 | 매출/일부 마진·영업이익/현금흐름만 지원 | 원문 문맥을 포함한 기업별 핵심 facts 추출·정답 대조 필요 |
| G03 / §4 SPCX | 연결·사업부 실적, 회선·월 ARPU, 누적 현금흐름·투자지출·범위 | 연결 USD 표준 iXBRL 일부만 지원, 핵심 사업 지표 제외 | 두 기업 전용 매핑과 표 기간/단위·연결 범위 시험 필요 |
| G04 / §6A-B | SEC 첨부 선택, 10-Q 길이, 표 헤더·행·열·각주·부호 보존 | primaryDocument만 수집, 표 행 문자열·1000청크 한도 | 같은 accession 첨부 선택/표 문맥 보존·명시적 예산 실패 시험 필요 |
| G05 / §6C | 사업·전망·위험별 BM25+벡터/RRF, 기업별 불변 snapshot | 신규 생성은 전체 원문 전달·18만 자 초과 실패 | 작업별 snapshot registry와 기존 검색 재사용·원문 재검증 시험 필요 |
| G06 / §4-6 | 수치·문장별 근거 발췌와 정확한 위치, 독립 원문 수 | 공통 e1·일반 안내만 반환 | fact/검색 근거 각각 위치·발췌·출처 버전과 claim 참조 시험 필요 |
| G07 / §6-8 | input snapshot/revision, 생성 작업 상태·동시성1·중복 방지 | 생성마다 UUID, 실패 기록/중복 제어 없음 | additive migration, 영속 작업·동일 입력 재사용·실패 재시도·조회 무호출 시험 필요 |
| G08 / §5,6E | 작성/검토/공개/원문 시각·철회·후속 버전·고정 링크 | 승인/고정 GET 구현, 공개 시각·철회 불완전 | API/승인 해시 호환·철회/고정 조회·클라이언트 상태 시험 필요 |
| G09 / §5 | 실적 비교에 변화 표시, 근거 패널/모바일 시트·포커스, 사본 철회 경고 | 웹 #21 조회/저장 연결, 변화 열·접근성·철회 재확인 부족 | 웹 계약·숫자 렌더링·키보드·브라우저 저장/철회 시험 필요 |
| G10 / §8 | 고정40사례(튜닝24/검증16), 검색 방식 비교·중요 사실 전수 대조 | 합성 기능 시험만 있음 | 사례 목록과 분할 고정, 검색 평가 실행·실제 콘텐츠 대조 결과 별도 기록 필요 |
| G11 / §7-8 | 로컬 전체·CI·이미지·실모델/두 콘텐츠 공개·작은 부하 인수 구분 | 이전 코드 로컬/CI/배포, 새 생성 실패 | 이번 수정 로컬/CI 기록. 실제 모델/승인/배포/부하는 미실행이면 미완료로 유지 |
| G12 / §9 | 이후 읽기 전용 에이전트·Alpaca 재사용 | 후속 단계이며 구현 안 됨 | 이번 P0에서 제거하지 않는다. 첫 두 기업 공개 뒤 계획 단계대로 진행 |

## 오늘 작업 카드

목표: G01~G09의 코드 누락을 계획에 맞춰 보완하고, G10의 평가 입력·실행 경로 및 실패/권한 회귀를 포함해 로컬과 CI를 검증한다. G11의 운영 콘텐츠 승인·부하 인수는 코드 시험과 구분한다. 실제 운영 결과 없이 첫 공개 완료라 쓰지 않는다.

외부 조건: Codex의 WSL 접근은 E_ACCESSDENIED였으며 일반 PowerShell의 Ubuntu Docker 검증이 필요할 수 있다. 로컬 SEC HTTP는 automated-tool 차단이 관측됐다. 운영 비밀값을 복사하지 않고 원문 확보/실제 모델 인수의 조건과 결과를 별도로 기록한다. 막힌 외부 조건을 이유로 지표나 검색 경로를 제외하지 않는다.

검증 결과와 수정 경로는 이 표의 각 ID에 후속 기록한다. 원본 계획의 완료 기준을 낮춰 변경 완료로 표시하지 않는다.

## 구현 대조 결과

| ID | 이번 수정 경로 | 코드/로컬 상태 | 실제 인수에서 확인할 것 |
|---|---|---|---|
| G01 | InsightNumberRenderer, StructuredInsightService, 웹 InsightDocument/contract | 매출 본문·YoY/%p·전환/분모·기간·단위 경계 시험. Java 집중 및 웹 단위 통과 | 실제 Gemini 문장의 숫자·설명·방향 대조 |
| G02 | CamtFinancialFacts, FinancialFact, ExtendedFinancialFactsTest, 고정 수치 사례 | 매출/GAAP·non-GAAP 이익·마진·순이익/EPS/CFO/세 전망을 지원. 음수·분모·전망 조건 시험 통과 | 원본 HTML 파일에서 전수 추출, 반올림 본문 정책과 비교표 일치 |
| G03 | SpcxTableFacts/FilingTable, FinancialMetricLabels | 연결/사업부·회선/ARPU·EPS·누적 CFO·현금 취득과 회사 보고 자본지출을 구분하는 합성 표 시험 통과 | 실제 중첩 표/iXBRL 문맥, 합병·연결 범위·사업별 위험 검토 |
| G04 | SecAttachmentCatalog/Client, FilingIngestionService/Chunker, V7 | 같은 accession 첨부 선택·외부/상위 경로 거부·spans·1201문단 보존·재파싱 버전 보존 시험 | SEC 실제 수집·첨부 목록·원본 크기·청크 수. 기존 예산 초과는 실패로 보고 |
| G05 | InsightSearchSnapshots registry + OpenSearchEvidenceSearch.searchDocument | 전역 index 교체/전체 문서 프롬프트 제거, 세 주제 검색과 DB 버전/해시 대조 연결. 실제 엔진 시험은 전체 검증에서 확인 | 실제 기업별 세대 구축·임베딩 비용·한국어 질의/영문 근거 |
| G06 | fact별 evidence, 검색 chunk/ordinal/발췌·SourceVersion, 웹 값 클릭 | 한 문서 여러 청크를 독립 원문으로 세지 않음. 원문/청크 변조·근거 참조 회귀 통과 | 실제 발췌·헤더·각주 충분성 및 문장 귀속 정확성 |
| G07 | V6, InsightGenerationRuns, operator run/retry | 동일 성공 입력 1초안·채팅 모델 writer lease·실패 단계·명시적 재시도·lease 상실 거부 | 실제 프로세스 중단/재시작·모델 및 검색 비용·EC2 경합 |
| G08 | 승인 coverage/hash, 공개 시각·supersedes, withdraw/고정 GET | 누락 콘텐츠 승인 차단·미승인404·철회 빈 본문·조회 무호출 시험 | 첫 두 실제 승인본·직접 URL·이전 이미지 호환과 배포 smoke |
| G09 | 웹 contract/PublishedInsights/InsightDocument/SavedPublicationView | 변화 열·원문 dialog/모바일 sheet·포커스 복귀·저장본 철회 재확인. 새 browser 시나리오 통과 | 전체 브라우저 회귀 최종 결과·실제 API 연결 및 실제 콘텐츠 가독성 |
| G10 | insight-quality-cases.json, 관련 DynamicTest, RetrievalMetrics, operator evaluate | 40 고정 회귀(16/8/8/8), 분할24/16 및 검색 평가 실행 경로 구현 | 이 개발 회귀의 holdout 표기를 독립 실모델 홀드아웃 성과로 세지 않음. 실제 qrels·Gemini 요약의 의미/번역·누락·최종16사례 검토 필요 |
| G11 | 기존 local verify.sh 및 PR 게이트 사용 | Windows 집중 78/JAR 통과. 현재 수정의 Ubuntu 전체·Docker/CI는 결과 대기 | 이번 요청은 push·CI까지. 실모델/콘텐츠 승인·배포·부하는 이 결과로 대체하지 않음 |
| G12 | 원본 계획 §9 및 현재 제품 방향 유지 | P2의 읽기 전용 도구·질문과 근거 비교/설명 범위를 삭제하지 않음 | P0 실제 두 기업 공개 뒤 기존 단계로 구현 |

## 오류와 수정 기록

- 첫 표 파서에서 Jsoup select가 자기 자신을 포함해 모든 표를 layout wrapper로 제외했다. 실제 자식 표만 검사하도록 고쳤다.
- 사업부명으로 된 열 헤더를 매출 데이터 행으로 오인해 영업이익 값이 연결 실적으로 충돌했다. 숫자 없는 헤더를 보존하고 모든 사업부 재무 행에 열별 segment를 적용했다.
- SEC 원문 대조에서 분기 회사 보고 자본지출과 9개월 유형자산 취득 현금유출이 다른 개념임을 확인해 metric/기간/원문 부호를 분리했다. EPS와 가중평균 주식 수도 구분한다.
- 40사례의 원문 변조 시험이 다음 사례의 파일까지 공유해 실패했다. 사례별 임시 디렉터리로 격리했고 마지막 집중 실행 78개가 통과했다.
- 로컬 SEC 다운로드는 automated-tool 차단으로 실패했다. 웹을 통한 원문 내용 대조와 합성 HTML 시험을 원본 HTML 인수 성공으로 표시하지 않는다.

집중 로그: workspace work/tools/insight-plan-alignment-focused.log. 전체 로컬·CI와 실제 원문 인수 결과는 확인 후 아래에 추가한다.

2026-12-04 로컬 최종: Java188/OpenSearch4 모두 실패·오류·생략0, JAR·Docker 성공과 LOCAL_VALIDATION_PASSED(11:45 KST). Docker manifest list sha256:db9d60062c80f819fd9fc5cc3dfba9f2105964131192884c1aa1d8d222acb472. G05의 실제 엔진 연결과 G11의 로컬 검증까지 확인했다. 웹 PR21 head15141667은 check/test47/build/dist/routes 및 Linux browser26을 포함한 CI와 Vercel 미리보기가 성공했다. 실제 SEC 전체 HTML·Gemini 의미 품질·내용 승인/운영 공개·부하는 여전히 별도 인수이며 완료로 세지 않는다.
