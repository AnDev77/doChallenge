# 실제 뉴스 로컬 인수 — 2026-12-11

사용자 요청: 로컬 개발용 키로 실제 Alpaca 뉴스/가격과 Gemini 요약·상승/하락 근거를 생성하고 원문 숫자·내용을 대조한다. GitHub/Actions/원격 게시/운영 배포는 실행하지 않는다. 원문·키·초안은 Git/Docker 제외 private runtime에 보관한다.

같은 날 후속 지시로 **로컬 검증 완료 후 현재 작업 push**가 허용됐다. 기존 origin 계정을 사용해 feature branch만 게시하며 Actions 수동 실행·PR 생성·병합·운영 배포는 이 허용에 포함하지 않는다. 아래 작업 중 원격 미실행 기록은 당시 시점이며 최종 push 결과는 종료 근거에 별도 기록한다.

## 실행 중 발견·수정

첫 CAMT 수집은 7일 구간 기사0, 공식 캘린더/SIP split 일봉43개, 최신 거래일12/10이었다. `NO_NEW_INFORMATION` 초안을 저장했고 모델은 호출하지 않았다. 독립 Decimal 계산에서 종가83.295/직전87.5 → -4.805714%, 거래량 비율2.575322가 Java 결과와 일치했다. 뉴스가 없다는 사실을 가격 원인이 없다는 확정으로 바꾸지 않았다.

SPCX 실제 기사13개는 저장됐지만 모든 색인 job이 RETRY_WAIT/NEWS_INDEX_EXTERNAL_FAILURE였다. 키 존재·모델 목록과 제품 GeminiQueryEmbedding 자체의 768차원 응답은 정상. DB의 embeddingCallsToday13은 이 때 네트워크 성공 수가 아니라 예약 수다. 실제 실패는 Spring `@Repository` CGLIB proxy의 public 필드에 직접 접근해 JSON mapper/JDBC가 null인 경계였다. 수집 메서드는 target에 위임돼 성공했지만, operator/search의 직접 필드 접근은 target에 위임되지 않았다.

`NewsRepository` 필드를 private로 바꾸고 getter 메서드를 통해 target 의존성에 접근하게 했다. NewsPipelineOperator/NewsSearchConfiguration/NewsIndexWorker/NewsEvidenceSearch/IncrementalDailyEvidenceSource와 관련 시험을 수정했다. 새 NewsRepositoryProxyTest는 실제 Spring 예외 변환 proxy와 target JDBC/mapper 경계를 검증한다. WSL prod 인수도 직접 new 한 저장소 대신 실제 주입된 Repository bean으로 수집→색인→검색하도록 보완했다. 이전 합성 통과와 실제 bean 인수를 혼동한 시험 빈틈을 수정한 것이다.

키·provider·모델을 임의로 바꾸거나 Python 요약 우회를 하지 않았다. 연결 진단용 소규모 모델 조회/임베딩 호출은 제품 초안으로 세지 않는다. 이미 저장한 원본/버전/실패 기록은 유지하고 검증한 새 이미지로 기존 job의 정상 재시도 경로를 사용한다. 기존 FAILED 유료 생성의 무조건 재시도는 하지 않는다.

## 원문 대조 방법

표준 gemini-3.5-flash의 실제 첫 응답은 숫자 토큰을 모두 사용했지만, Java 종가/직전 종가의 중복 provenance ID(m-current/m-previous)를 모델이 추가하지 않아 반려됐다. 수정 응답은 원문 `October-quarter`를 올바르게 `10월`로 번역했으나 월 이름의 숫자 fact가 카탈로그에 없어 다시 반려됐다. 이는 원문에 없는 숫자를 허용할 문제가 아니라 서버가 제공할 근거 계약의 빈틈이었다. v4는 실제로 사용한/선언한 MARKET_FACT 토큰에 서버가 확정된 원본 ID만 붙이고 뉴스 인용은 자동 생성하지 않는다. 또한 원문 날짜/quarter 문맥의 영어 월 이름을 MONTH fact로 제공하고, 20거래일 계산기간도 명시적 서버 fact로 제공한다. 숫자·없는 fact·원문 인용·미사용 fact 검증은 유지한다. 새 회귀는 출처의 자동 확정과 뉴스 인용 부재 거부, December→12/October-quarter→10 변환을 확인한다. May 조동사 등 날짜 문맥이 아닌 단어는 추출하지 않는다.

실제 색인13건을 복구한 뒤 첫 Gemini 생성/1회 수정이 숫자 참조 검증에서 거부됐다. 기존 수정 요청은 이전 응답과 오류 위치를 전달하지 않아 같은 형태 오류가 재발할 수 있었다. source-bound-v3에서 원문/numberCatalog를 유지한 채 이전 응답·정확한 숫자 오류 문장 경로·이유를 untrusted repair 데이터로 전달하도록 수정했다. 유용한 숫자를 삭제하거나 검증을 완화하지 않는다. 1회 수정 상한은 유지한다. non-web generate에서만 private audit-directory를 명시하면 각 모델 응답/검증 결과를 원격·공개 로그와 분리해 보관한다. 새 회귀는 숫자 오류→정확한 피드백→실제 숫자 보존과 유료 재시도 경계를 확인한다. 모델 정책 버전은 과거 실패 결과를 수정하지 않고 새 생성 식별자에 포함한다.

`deploy/local/audit-news-numbers.py`는 원본 raw JSON과 manifest SHA를 확인하고 raw 일봉·공식 캘린더로 Decimal 수익률/20거래일 거래량을 독립 재계산한다. 저장된 기사 원문에서 실제 인용과 숫자 span·렌더링·발행 시각·장후 인용 배제를 대조해 private verification.json을 저장한다. 문장 의미/수치 귀속은 별도로 읽고 검토한다.

사용자용 private review.md는 중복 원문 인용을 줄이고 출처 URL당 최대20단어 발췌를 표시한다. 기계 검증용 전체 인용/원본과 모델 audit는 private runtime에 유지하며 공개/원격 artifact에 복사하지 않는다.

특히 SPCX 입력의 $24 billion은 Starbase 데이터센터 추정 비용, $50 billion은 Arizona 사업 규모/승인, 2026년3GW/2027년추가10GW는 계획이다. Broadcom의 $35.4 billion 매출을 SpaceX 매출로 바꾸면 실패다. NDA 관련 의회 질의는 확정 위법/처벌이 아니다. 긍정 재료와 의회 감독 위험, 실제 관측 수익률, 가능한 배경과 미확인 인과를 구분한다.

Publisher 원문을 web 도구로 추가 조회했을 때 PRNewswire ASI는 열렸지만 Morningstar/Barchart는 접근되지 않았다. 이후 실제 렌더링 브라우저에서 Morningstar의 CFO/Arizona/Broadcom 3기사 본문을 직접 읽었다. Barchart는 빈 페이지로 남아 publisher 전문 확인을 하지 못했다. 제공본문과 publisher 원문은 구별하며 동일한 문서/발행 시각이라고 주장하지 않는다.

실제 대조 차이: CFO 원문에는 AI 매출 성장률/매출, 고객 집중·해지 조건 등이 더 있으나 공급본문에는 없다. 원문 발행 시각은 이전 가격 구간에 걸리고 피드 생성 시각과 다르며, 행사 날짜 표현에도 차이가 있어 이 기사는 새 가격 촉매에서 제외하는 검토 의견을 남겼다. Arizona 원문의 특별용도 승인과 잠재 용량/일자리 계획은 제공값과 맞지만 주민 반대 등이 공급본문에서 빠졌다. Broadcom 매출은 실제 Broadcom 지표이고 SpaceX 고객 지목은 분석가의 추정이며 확정 공시가 아니다. 이 제약을 숫자를 새로 주입하는 방식으로 우회하지 않고 입력/검색 manifest에 묶은 검토 피드백으로 전달한다.

v5는 정확한 한국어 금액 단위(예: billion→억 달러)를 서버 BigDecimal로 표시하고 원래 span/value/scale를 보존한다. 중복 단위도 정규화한다. `National Airspace System/airspace/reentry/telemetry`와 추가 용량·분석가 추정의 용어/의미 보존을 지시한다. SOURCE_NUMBER는 해당 숫자가 실제 들어 있는 제공본문 인용을 요구해 제목만 붙인 인용을 막는다. UNKNOWN의 임의 인용도 검사하고 INSUFFICIENT 분류를 요구한다.

nonweb generate의 선택적 review-feedback.json은 inputSha/searchManifest에 묶이며 내용 hash가 새 generation key와 provenance에 포함된다. 같은 피드백은 결과를 재사용하고 바뀐 검토는 새 revision이다. 특정 기사를 가격 원인에서 제외할 수 있고 이 제한은 서버가 검증한다. 검토 의견은 추가 사실 근거로 취급하지 않는다. 수정본을 만들기 전에 기존 초안/실패/audit를 보존한다.

v5 최초 전체 시험312개 중 추가 뉴스 출처 차단 회귀 한 건이 실패했다. 시험에서 뉴스 source ID를 지우고 그 ID의 quote는 남겨 둬 새 인용 검사에서 먼저 거부된 것이었다. 출처가 없는 상태를 정확히 시험하도록 quote도 비우고, 뉴스 인용을 서버가 임의 생성하지 않는다는 기존 의도는 그대로 재검증한다.

v5 재검증은 Java312/MySQL13/OpenSearch5/newsSystem10/인프라11/JAR/Docker와 WSL prod 프로필 인수가 통과했다. 실제 Gemini 첫 응답은 JSON이 아닌 텍스트였고 한 번의 수정 응답은 제목 `$50 Billion`/본문 `$50 billion` 대소문자 차이에 걸렸다. 추가로 원문 `nine buildings`를 숫자9로 번역할 카탈로그가 없었다. 실패 기록은 보존하고 v5를 합격 초안으로 세지 않는다.

v6는 정확한 원문 인용 검사를 그대로 둔 채 같은 근거의 숫자 span 대소문자만 정규화한다. 값/단위가 다른 인용은 계속 거부한다. `nine buildings`처럼 단위가 붙은 단일 영어 수사0~20을 수치 fact로 제공하며 `One analyst`나 `twenty-one jobs`의 일부를 잘못 추출하지 않는 회귀를 추가했다. 이는 모든 영어 수사 해석기의 구현을 뜻하지 않는다. JSON MIME 설정은 기존에 있었으며, 응답에 thoughts를 포함하지 않도록 명시했다. 실제 로컬 Gemini만 출력 예산16384/LOW thinking으로 설정했다. 최초 비JSON 응답의 제공자 내부 원인은 단정하지 않는다. [사용한 Spring AI 1.1 공식 설정](https://docs.spring.io/spring-ai/reference/1.1/api/chat/google-genai-chat.html)을 확인했으며, 기능 라이브러리 업그레이드나 제공자 변경은 하지 않았다.

v6 전체 Java313/MySQL13/OpenSearch5/newsSystem10/인프라11/JAR/Docker는 통과했다. 유료 재생성 전에 저장된 v5 수정 응답을 추가 검토해, CFO의 피드 분류가 IN_PRICE_WINDOW여서 올바르게 background로 옮긴 응답도 기존 검사와 충돌함을 발견했다. v7은 입력/검색 해시에 묶인 `backgroundEvidenceIds`를 검토 의견으로 받되 반드시 가격 근거 제외 목록의 부분집합만 허용한다. publishedAt 원본은 보존하고 분류의 기준을 REVIEW_FEEDBACK_BACKGROUND로 명시한다. 모델 입력·검증·저장에 같은 분류를 쓴다. 자동 원발행 시각 수집/정규화와는 구분한다. v7 새 회귀의 최초 compileTestJava는 record 접근자 location을 locator로 잘못 쓴 시험 코드 때문에 실패했고 수정 후 전체 재검증했다. 이 실패를 시험 통과로 계산하지 않는다.

v7은 Java314/MySQL13/OpenSearch5/newsSystem10/인프라11/JAR/Docker와 WSL prod 인수를 통과했지만 실제 Gemini 초기/수정 모두 `{{numberCatalog.ID.display}}` 형식을 써 기존 `{{ID}}` parser에서 반려됐다. 수정 응답에 연도 연결 오류와 literal20일/두 번째 priceContext의 수익률 누락도 있어 합격으로 쓰지 않았다. v8은 카탈로그 ID·declared fact/evidence가 일치할 때 명시적인 `.display` 경로만 동일 숫자 참조로 해석한다. 다른 property/없는 ID는 거부한다. 수정 요청에 모든 claim의 오류 경로를 함께 전달하되 외부 모델 호출은 초기+수정1회의 상한을 유지한다. source number/원문 인용/계산/가격 근거 제한은 그대로다. 새 회귀는 여러 문장의 오류를 한 번의 수정으로 전달·교정하고 숫자를 보존하는지 검증한다.

실제 로컬 v8 생성 설정은 같은 Gemini Flash의 HIGH thinking/max32768/개별 호출240초다. 이는 품질 대조용 명시 설정이며 모델 제공자·운영 설정을 바꾸지 않는다. 연도에 붙는 목표·추가 용량 귀속과 상시 일자리 번역을 보완했다. 숫자 참조 검사만으로 연도/주체의 의미적 정확성이 보장된다고 주장하지 않고 결과 전체를 별도로 읽어 대조한다.

## 변경 구조·범위

- 저장소·색인 경계: NewsRepository와 주입 소비자, NewsRepositoryProxyTest/NewsProductionAcceptanceMain. 실제 Spring proxy target을 통하는 접근으로 교정했다.
- 생성·수치 경계: DailyBriefingService/DailyNumberCatalog, DailyBriefingFlowTest/DailyNumberCatalogTest/DailyReviewFeedbackTest. 숫자 보존·의미 검토·재생성 식별자를 연결했다.
- 로컬 인수 도구: run-actual-news.sh/generate-captured-news.sh/render-news-review.py/audit-news-numbers.py와 runbook. 유료 생성과 독립 계산·사람 검토·공개 승인을 분리했다. Python은 로컬 계산/보고서 보조이며 제품 요약 생성은 Java/Spring AI다.
- 계획·사용자 요청에서 제외한 제품 기능은 없다. 이번 인수는 실제 로컬 생성·대조이며 자동 승인·공개·뉴스 전문 수집·원발행 시각 정규화·운영 예약 완료로 범위를 바꿔 표현하지 않는다. GitHub/Actions/운영 서버는 조작하지 않았다.

## 남은 인수 조건

피드 시각과 출판사 원발행 시각을 자동 대조해 가격 근거 구간을 정규화하는 작업, 제공본문 밖의 중요한 반대 근거/지표 누락 보완, 접근하지 못한 Barchart 전문 대조는 남는다. 이번에는 검토 의견으로 확인된 CFO 기사의 가격 근거 사용을 막았다. 뉴스 없는 CAMT의 하락 이유는 근거 부족으로 남겨 두며, 원인을 임의로 만든 요약으로 대체하지 않는다. 공개 사용 허용 설정/실제 내용 승인과 공개본 웹 인수는 실행하지 않는다.

CAMT 추가 웹 조사에서는 12/9 Needham의 Buy 유지·목표가130→120달러 하향을 MarketBeat/GuruFocus에서 확인했다(Needham 원 보고서는 미열람). 해당 보도는 Alpaca 현재 수집에 없으며 모델 입력/공급자 캡처에 주입하지 않았다. 12/9 장중 가격을12/10 종가와 섞거나 전날 사건을 당일 새 촉매로 단정하지 않는다. 따라서 CAMT feed0는 전 세계 뉴스 부재가 아니라 확인된 커버리지 빈틈이다. 이 종목의 원인 설명 품질은 미완료로 남고, 사용 범위/기사 매핑을 확인하는 보완 수집이 후속 필수다. private CAMT/source-comparison.md에 별도 조사/원문 링크·범위를 기록했다.

## 최종 실행 근거

v8 전체 로컬 검증: Java315/MySQL13/OpenSearch5/newsSystem10/인프라11, 오류·실패·생략0, JAR/Docker/LOCAL_VALIDATION_PASSED. 별도 WSL prod 프로필은 실제 주입 Repository proxy→합성 수집/색인/검색·공개 제한 경로로 WSL_NEWS_PRODUCTION_PROFILE_PASSED를 확인했다. 합성 인수와 실제 모델 호출을 구분한다. 로그는 Git 제외 build/local-validation.log 및 build/news-production-validation.log, 작업 공간 work/tools의 v8 실행 기록에 보존했다.

실제 SPCX v8 초안은 e9646d1e-3c24-447e-901e-7a6dd1498e02, SHA8c531e3a32855e4c48a86c3cfe33792830d6959d6f7c94389f5aefeed24a1842, REVIEW다. 초기 UNKNOWN 분류 오류를1회 수정한 결과가 통과했다. 가격139.22/137.98=+0.898681%, 거래량1.002740배를 raw4페이지로 독립 계산했고 수치 참조23개·인용14개를 검사했다. 전체 내용을 읽어 금액 귀속·목표 연도·추가 용량·NAS/재진입 번역·예상/승인/의회 질의의 범위를 대조했다. 같은 입력/검색/의견의 재실행은 같은 ID/hash를 반환했고 신규 모델 응답 파일이 없었다. 세부 publisher 접근 한계와 '10월 종료 분기'/'자료 요청' 편집 권장은 private source-comparison.md에 남겼으며 공개 승인으로 바꾸지 않았다.

새 이미지 실제 로컬 Java→Vite 읽기→Chromium에서 CAMT/SPCX 모두 UNAVAILABLE를 확인했다. REVIEW가 공개본으로 노출되지 않았고 fixture routing을 사용하지 않았다. 웹 check/54단위/build/dist/직접URL16개/desktop+mobile30개도 통과했다. 승인된 실자료 요약의 공개 화면 인수는 아직 아니다. 키/raw/초안은 Git과 Docker build context에서 제외했다.

## Learner's High 대조

p.12 실제 연결 검증: 직접 생성한 저장소 시험과 실제 Spring proxy/제품 이미지의 차이를 재현·수정했다. p.6 불변 원본/재시도: 저장된 기사·job을 유지해 재수집/수동 DB 위조로 성공 처리하지 않는다. p.13 품질: 원문 숫자와 귀속·관측 등락·인용/시간·반대 근거를 구분하며 숫자가 맞는 것과 인과가 입증되는 것을 구분한다. 실제 모델·실자료 결과는 위 종료 근거와 구분 없이 부풀려 쓰지 않는다.
