# 로컬 실제 뉴스·등락 근거 생성

2026-12-11. 공급원 Alpaca·모델 Gemini는 기존 결정을 따른다. GitHub/Actions/AWS를 사용하지 않는다. 실제 기사와 시세로 만든 초안과 합성 자료의 시험 성공을 구분한다.

## 한 번 준비

저장소 루트 `.env.local-news`의 `ALPACA_API_KEY_ID`, `ALPACA_API_SECRET_KEY`, `GEMINI_API_KEY`에 **로컬 개발용** 값을 저장한다. Git 제외와 Docker context 제외 대상이다. 운영 키를 가져오지 않는다. Alpaca Paper 키는 `ALPACA_TRADING_ENVIRONMENT=paper`, Live 키는 `live`다. 주문 API는 호출하지 않는다.

나머지 설정: `BRIEFING_CHAT_PROVIDER=google-genai`, 기존 `GEMINI_CHAT_MODEL`, `BRIEFING_MAX_COMPLETION_TOKENS=8192`, 기존 공급원 사용 설정을 기록하는 `APP_DAILY_ALPACA_CONTRACT_REFERENCE`, `APP_DAILY_ALPACA_ALLOWED_STORAGE/EMBEDDING/LLM_TRANSFER=true`. 설정값만으로 실제 계약 범위가 입증되는 것은 아니다. `APP_DAILY_ALPACA_ALLOWED_PUBLIC_DISPLAY=false`가 기본이다. 키를 Git/채팅/명령 인자/공개 로그에 넣지 않는다.

Java 전체 로컬 검증과 `shockgraph-api:local-validation` 이미지 빌드를 먼저 완료한다. 로컬 도구의 Ubuntu Docker를 사용한다.

## 실행

```bash
bash deploy/local/run-actual-news.sh --prepare  # 로컬 DB/API만, 공급자 호출 없음
bash deploy/local/run-actual-news.sh --monitor  # API 로그를 보고 WSL 세션도 유지
bash deploy/local/run-actual-news.sh CAMT
bash deploy/local/run-actual-news.sh SPCX
```

Windows PowerShell에서는 해당 체크아웃의 WSL 경로로 이 스크립트를 실행한다. `deploy/runtime/local-news/`에 로컬 무작위 DB/JWT 설정, 실행별 비공개 로그·캡처·`draft.json`·`review.md`를 보관한다. 원문 전문과 개인 키는 공개 산출물로 복사하지 않는다.

순서: 키 존재 검사(값 비출력) → 기존 격리 검색 스택 기동 → 실제 자료 전용 로컬 MySQL/Redis → 최초 7일 증분 수집 → 최대 20개 색인 job/UTC 문서 embedding 예산 600 → 작업 상태 → 공식 캘린더·동일 feed/조정 종가·뉴스 캡처 → 원본 검증 import → 고정 증분 근거 선택 → Gemini 초안 → 구조·인용·수치·시점 검증 → 검토 보고서다. 키가 없으면 네트워크 호출 전에 종료한다. 모델 실패를 임의 문장으로 대체하지 않는다. 기존 FAILED 생성은 재실행으로 자동 유료 재시도하지 않는다.

API는 loopback `127.0.0.1:18090`, MySQL은 `13326`의 `shockgraph_news_local_actual`, Redis `16389`다. 합성 시험 DB와 분리하고 OpenSearch는 기존 로컬 `19200`에서 별도 Gemini 계약의 뉴스 인덱스를 쓴다. DB 삭제·운영 접속·배포·공개 승인·예약 실행은 이 스크립트에 없다. WSL이 종료되면 컨테이너도 멈출 수 있어 실행 시작 시 `up --wait`한다.

웹 저장소에서는 `npm run dev:local-news`로 `http://127.0.0.1:5173`을 연다. 이 명령에서만 `/api`를 위 Java API로 전달한다. 브라우저는 같은 출처의 API를 읽으며 키를 받지 않는다. 기본/공개 Vite 빌드에는 이 proxy가 적용되지 않는다. REVIEW만 존재하면 화면은 공개본 없음 상태가 맞으며 합성 문장으로 채우지 않는다.

이 PC에서 Windows→WSL localhost TCP 연결은 거부되는 상태를 확인했다. Windows의 명시적 로컬 웹 명령은 WSL `--exec curl`로 공개 GET을 읽으며 쓰기는 405로 차단한다. Java는 Linux loopback에 그대로 둔다. `--monitor` 창을 열어 둬 API 상태를 관측하고 WSL 세션도 유지한다. 이 경로는 로컬 뉴스 읽기 인수용이며 회원 쓰기 인수나 운영 proxy로 쓰지 않는다.

Alpaca SIP 일봉 사용이 허용되지 않으면 오류를 기록하고 feed 변경에 따른 가격 기준을 명시해야 한다. 다른 feed로 조용히 대체하지 않는다. SPCX는 실제 API가 반환하는 issuer name/asset UUID를 확인하고 과거 동명 ETF를 SpaceX 가격으로 연결하지 않는다.

## 내용 인수

`review.md`에서 거래일/자료 기준, 비교 종가·등락률·거래량, 새 뉴스/이전 배경/장후 소식, 보도된 설명·가능한 배경·연결 근거 부족, 반대 근거, 원문 URL/인용/기사 버전/원본 해시를 확인한다. BigDecimal 계산 및 원문 숫자 토큰만 렌더링하며 유용한 숫자를 임의로 빼지 않는다. 인용 문자열 일치는 문장 의미의 정확성을 보장하지 않으므로 실제 원문을 읽어 대조한다.

뉴스가 없더라도 관측된 등락률은 표시하고 이유를 확인할 근거가 없다고 밝힌다. 색인이 대기/실패한 경우를 뉴스가 없는 경우로 처리하지 않는다. 일부 준비된 근거만 쓰면 PARTIAL이다. 관측 수익률이 있는 새 뉴스 초안에서 등락 설명을 비우면 검증 실패다.

스크립트 성공은 **REVIEW 초안 생성**이다. 승인·사용자 공개·웹 실제 API 인수 성공을 뜻하지 않는다. 검토 후 기존 DailyOperator의 ID+해시 승인 절차와 사용 범위 설정을 별도로 적용한다. 공개 GET은 모델/Alpaca를 호출하지 않고 저장본과 현재 원본 제한을 확인한다. 정정은 이전 공개본을 STALE로 만들고 기존 ID의 내용을 덮어쓰지 않는다.

외부 예약은 이번 로컬 전환에서 활성화하지 않았다. 이 실행 경로는 단계별 상태를 남기는 수동 로컬 인수이며 GitHub 중단 중 무인 운영이 된다는 뜻이 아니다.

## 같은 원본의 내용 재검토

`bash deploy/local/generate-captured-news.sh <deploy/runtime/local-news 아래 기존 실행의 절대 경로>`는 검증한 캡처의 input/manifest를 유지해 새 정책으로 초안을 생성한다. 재수집·공개 승인을 하지 않는다. 같은 정책·모델·검색·검토 의견이면 저장 결과를 재사용한다. 과거 실패의 무조건 유료 재시도는 하지 않는다.

필요할 때 실행 폴더의 `review-feedback.json`에 `inputSha256`, `searchManifestSha256`, `instructions`, `excludeFromPriceContext`를 둔다. 대상은 저장 초안의 provenance와 정확히 같아야 하며, 제외 목록은 선택된 근거 ID만 허용한다. 의견 파일은 실행별 private audit 폴더에 복사되고 SHA가 생성 식별자/결과 provenance에 남는다. 의견에는 원문에 없는 숫자를 새 사실로 넣지 않는다. 피드 시각과 원발행 시각의 차이, 번역/귀속 오류, 특정 기사의 가격 설명 제외 같은 검토 제한에 쓴다. 이는 출판사 원문 전문 수집이나 원발행 시각 자동 정규화를 구현했다는 뜻이 아니다.

원발행 시점 대조로 과거 배경임을 확인했다면 선택적으로 `backgroundEvidenceIds`를 함께 지정한다. 해당 ID는 반드시 `excludeFromPriceContext`에도 있어야 한다. 피드의 publishedAt은 덮어쓰지 않고 `temporalRole=BACKGROUND`, `temporalRoleBasis=REVIEW_FEEDBACK_BACKGROUND`로 분류 근거를 남긴다. 모델 입력·검증·저장 결과 모두 같은 분류를 사용한다. 사람이 확인하지 않은 원발행 시각을 자동으로 알아냈다는 뜻은 아니다.

숫자 검증은 `audit-news-numbers.py <실행 경로>`로 raw 페이지 SHA와 캘린더/일봉의 독립 Decimal 재계산, 인용/숫자 span을 확인한다. 이 검사는 의미 검토를 대신하지 않는다. 제공본문과 출판사 원문을 별도로 대조하고, 원문이 열리지 않으면 그 범위를 보고서에 적는다. 원문 전체나 키가 들어 있는 runtime은 Git에 추가하지 않는다.
