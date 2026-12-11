# 증분 뉴스 → 수치·등락 근거 요약 연결

2026-12-11. 당일 완료 기준은 실제 뉴스·가격의 요약과 상승/하락 근거다. 12/3 명세 §3.1/4/7과 12/8 수집 설계의 Daily 연결 단계를 구현한다. GitHub·Actions·운영 서버는 접근하지 않는다.

## 구조·선택 이유·추가 기능

V8 고정 캡처의 요약/승인/공개와 V9 증분 수집·비동기 검색이 별개였다. `IncrementalDailyEvidenceSource`는 `app.daily.news-source=incremental`에서 준비된 BM25/vector/RRF 뉴스와 기존 승인 공시 배경을 읽는다. 실적·사업 변화·위험별 선택이며 기존 capture 경로도 유지한다.

V10에 입력·범위/정책·모델/차원/청크 계약·기사 버전/문단/job/fence·선택 원문을 해시로 고정하고 manifest를 generation hash에 포함한다. 변경 가능한 검색 결과를 같은 생성 입력으로 취급하지 않고 동일 scope의 선택과 생성 결과를 재사용한다. 기존 migration은 수정하지 않았다.

생성 전/저장 전/승인/공개에서 원본·정책·종목 연결·색인 완료를 재검증한다. 새 정정은 이전 승인본을 STALE로 만들며 고정 링크의 내용을 덮어쓰지 않는다. 옛 입력 재승인은 막고 새 캡처를 요구한다. 원본 제한/변조 시 현재 API는 오류로 비노출하며 별도 자동 철회 HTTP 상태 모델은 추가하지 않았다.

뉴스와 관측 수익률이 있는 초안의 priceContext를 비우면 실패다. 모델에 Java의 방향·수치를 제공해 사건·관련 경로·반대 근거·확인 불가를 비교하도록 한다. 기존 source/fact 토큰·숫자 렌더링을 유지한다. 새 뉴스가 없어 모델을 호출하지 않아도 실제 등락률과 연결 근거 부족을 저장한다. 색인 대기/실패를 뉴스 없음으로 바꾸지 않으며 일부 준비된 근거만 쓰면 PARTIAL이다. `daily-source-bound-v2`로 새 정책의 생성 결과를 구분한다.

변경 경로: DailyEvidenceSource, DailyBriefingService, OpenSearchDailyEvidenceSource의 공시 배경 재사용, NewsEvidenceSearch 계약 식별, NewsRepository 완료 fence, IncrementalDailyEvidenceSource/V10, 연결 통합 시험.

## 실행·사용자 요청과의 차이

`deploy/local/run-actual-news.sh`, `news-actual.yaml`, `render-news-review.py`, [로컬 실행 지침](../daily/local-actual-news-runbook.md). Git/Docker 제외 설정 파일, 별도 실제 자료 로컬 DB, 격리 검색의 Gemini 계약 인덱스, 20 job/UTC 문서 embedding 600 예산, 비공개 실행별 원문·초안·대조 보고서다. `--prepare`는 키 없이 DB/API만 준비한다. 자동 유료 재시도/승인/예약/배포는 실행하지 않는다.

웹 PARTIAL 문구를 뉴스·시세로 바로잡고 `dev:local-news`에서만 loopback API에 같은 출처로 연결한다. 회사 목록/인사이트·채팅/저장 계약은 유지한다. 웹 Review.md에도 별도 기록한다.

실제 Alpaca/Gemini·사용자 공개는 설정/실행 후 별도 인수한다. 코드·합성 통과를 실제 콘텐츠 완료로 세지 않는다. 원격 CI/ECR/AWS·공개 서비스·외부 예약은 사용자 금지로 미실행이다.

## 검증·오류·한계

최초 집중 DailyFlow11+실제 MySQL/OpenSearch 연결3, 다음 집중 하락/설명 누락/승인 전 정정을 포함해 성공했다. 이후 PARTIAL·생성 중 제한 시험을 추가했다. 웹 check/단위54/build/dist와 데스크톱·모바일30개 성공, 로컬 Vite 설정 추가 후 check/build/dist 성공. 최종 Java/이미지/WSL 결과는 아래에 기록한다.

문서 추가 패치의 기존 문맥 불일치로 두 차례 적용이 거부돼 정확한 문맥으로 분리했다. 코드 손실은 없다. 집중 시험 실패는 없었다. 인용 문자열 일치가 의미/인과 정확성을 보증하지 않으므로 실제 원문 읽기·수치·내용 대조와 모델 비용 측정은 별도다.

## Learner's High 대조

p.6 정합성: 선택 버전/문단/fence 고정과 정정 재승인 차단. p.12 실제 MySQL/OpenSearch 준비·생성·승인/공개·변조/정정 회귀. p.13 품질/비용: 숫자 보존·관측 등락 설명 필수·동일 입력 재사용·보도/추론/부족 구분. 원본 질문에 대한 프로젝트 설계이며 원본이 RAG 방식을 제안했다고 귀속하지 않는다. 실제 품질/비용·운영 성공은 별도다.

## 최종 로컬 검증 — 2026-12-11

- Java304/MySQL13/OpenSearch5/뉴스 통합10, 오류/실패/생략0. 인프라11, 실행 JAR/Docker 및 LOCAL_VALIDATION_PASSED. Gradle5분31초+이미지 빌드. 로그 daily-incremental-full-validation-20261211.log SHA256 `814e7458a5c20cebfe10d095317209df927c8f5da974bd0b1cfc7f6239b6015c`.
- 로컬 image manifest list `sha256:b673ec678552d24d0f26cde19d8fbbf9b7efc3344b43f029f2a1b9c52fe11284`. ECR 배포 digest가 아니다.
- 같은 제품 이미지의 WSL prod·Flyway V10·기존 MySQL/Redis/OpenSearch 인수 및 WSL_NEWS_PRODUCTION_PROFILE_PASSED. 로그 daily-incremental-wsl-production-20261211.log SHA256 `c7549a328d4f14d5fdddbab31f12da0492c8e08b75e707808a59eb9cf24f8663`.
- 별도 실제 자료 DB/API도 --prepare로 prod 기동/healthUP 확인. 키/외부 제공자 호출은 하지 않았다. --monitor는 로그 관측과 WSL 세션 유지용이다.
- Windows→WSL loopback proxy 첫 검사는 502였다. 웹의 명시적 WSL 읽기 proxy로 보완한 뒤 실제 Java API→Vite→Chromium에서 CAMT/SPCX의 UNAVAILABLE·미승인 안내, 로컬 POST405를 확인했다. fixture 응답 주입이 없다. 전역 네트워크 설정·공개 bind는 변경하지 않았다.
- 최종 웹 check/단위54/build/dist 성공. 브라우저30개도 앞서 통과했다. 새 실제 뉴스/상승·하락 내용·승인 공개는 로컬 키 설정 후 인수할 항목이다. 로컬 설정은 값 없이 존재만 검사했고 비어 있었다. 사용자는 Alpaca의 Endpoint/Key/Secret 항목을 확인 중이다.

동시 최초 검색 요청은 같은 scope의 DB 유일 제약으로 한 고정 선택에 합류하지만 중복 검색용 embedding 호출을 exactly-once로 보장하지 않는다. 문서 embedding 예산과 query 호출 비용은 구분한다. 원격·운영·예약은 미실행이다.
