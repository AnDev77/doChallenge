# Alpaca 뉴스 수집·거래일 계산 리뷰 — 2026-12-08

사용자 요청: 기존 설계를 다시 묻지 않고 Alpaca로 뉴스 요약·실제 등락 설명·웹/자동화를 금요일까지 구현한다. 공급자를 다시 질문한 것은 설계가 없어서가 아니라 원본 확인 누락이었다. 원본을 `docs/references/shockgraph-us-fintech-priority-spec-2026-12-03.md`로 보존하고 AGENTS/실행 카드에서 연결했다.

## 변경 구조와 판단

| 파일 | 기능·선택 이유 |
|---|---|
| daily/MarketSession.java | 공급자 거래일을 뉴욕 시각→UTC로 변환. 휴일을 평일로 추정하지 않음 |
| daily/MarketBar.java, MarketMetrics.java | UUID/feed/조정/원본 해시와 BigDecimal. 직전 세션·20개 표본·상장 유효기간·누락·0·시각 검사 |
| daily/NewsArticle.java | 발행/수정/수집 구분, HTML 정리, 기사 URL·본문 버전 해시, 마감 전후 관계 |
| daily/AlpacaDataClient.java | 고정 HTTPS 읽기 API, redirect 금지, 전체 페이지, 중복/수정/예산/종목/세션 검사. vendor 오류 본문·키를 로그에 남기지 않음 |
| daily/RawNewsCaptureStore.java, NewsCaptureMain.java | SEC와 분리한 불변 JSON 원본·manifest, 메타데이터 갱신과 실제 입력 수정 구분. 동일 검증 이미지의 비웹 DB 없는 실행 |
| tests daily/*Test.java | 숫자 정확성·누락·상장 경계·DST/조기폐장·페이지 누락·정정·원본 손상·미래 자료 회귀 |
| docs/daily/alpaca-capture-contract.md | 실제 공급자 규칙·manifest·실행·미완료 범위. 일봉 거래량을 정규장 전용으로 잘못 표시하지 않도록 기준 명시 |

계획과 달라진 제품 범위는 없다. 첫 단계의 수집·계산을 구현했고 금요일 전체 범위는 유지한다. 신규 라이브러리/운영 DB 변경/웹 UI 변경/새 IAM 권한은 없다. 가격을 임베딩하거나 기사 감성으로 등락을 판정하지 않는다.

## 시험·오류·한계

첫 집중 시험과 JAR 빌드 성공. 전체 로컬·Redis·실제 OpenSearch·Docker는 진행 중이며 완료 시 아래에 별도 기록한다. 합성 HTTP 응답과 고정 Clock을 사용했으며 실제 Alpaca/Benzinga 데이터 접근·Gemini 품질·사용자 공개·새 뉴스 자동화는 아직 수행하지 않았다. HTTP gateway의 입력 제한은 시험했지만 실제 redirect/401/403/429 원격 인수는 미실행이다.

원본 명세 §4의 정규장 가격 창과 Alpaca 일봉 거래량은 분리한다. 공식 공급자 FAQ상 장외 체결이 일봉 거래량에 반영될 수 있어 `volumeBasis`를 명시했다. 이것은 새로운 제품 기능이나 일정 축소가 아닌 표시 정확성 보완이다. 최종 장후 캡처/수정 정책·공개 상태는 후속 구현에서 실제 검증한다.

오류 정정: 공급자 확인 질문을 반복하지 않도록 원본 명세 연결을 복구했다. 전체 테스트/CI/실자료 공개 전 완료형을 사용하지 않는다. 뉴스 import는 아직 없으며 로컬 collector manifest를 인증된 공개 데이터로 바로 신뢰하지 않는다.

## Learner's High 대조

p.6 DB/Storage: 기사 본문 버전과 수집 이력을 분리하고 콘텐츠 해시·원본 손상 검사를 적용했다. p.12: 페이지 누락·재수집·정정·시장 시각·수치 경계를 비밀값 없는 시험으로 확인한다. p.13: 뉴스와 가격의 동시성을 인과로 바꾸지 않는 근거/수치 계약을 후속 생성에 연결한다. 원본이 Alpaca/RAG 구현을 제시했다고 귀속하지 않는다. 실제 모델 품질·부하·비용 개선은 아직 검증하지 않았다.

원본 대조표·개발 기록·포트폴리오 근거는 각각 별도로 갱신한다.

## 로컬 최종 결과 — 2026-12-08 09:57 KST

Java 전체272개(뉴스 신규27개 포함), 실제 OpenSearch4개 모두 실패·오류·생략0. 격리 Redis 실행, 인프라6개, 실행 JAR, Docker 빌드 및 LOCAL_VALIDATION_PASSED 확인. 로그 `work/tools/alpaca-news-local-validation-20261208.log`, 로컬 manifest list `sha256:d73de90e2e325efeea9f6bc19f386f044d9d8cab1c05073cd4d844f58310f825`. 이는 로컬 이미지이며 ECR 배포 digest가 아니다. 원격 CI와 실제 공급자/뉴스 요약/공개/자동화는 별도 후속 인수다.

보존한 원본과 사용자 Downloads 문서 SHA-256은 `9b152127a0575cdff0531fe4d2a249add1879772c9641a55c7e9f3b9687338ea`로 일치한다. 원본 내용은 재작성하지 않았다.

로컬 이미지에서 PropertiesLauncher로 NewsCaptureMain 로딩도 확인했다. 네트워크/키/인수 없이 실행해 의도된 ALPACA_CAPTURE_FAILED IllegalArgumentException·종료1을 반환했고 Spring/DB는 시작하지 않았다. 첫 PowerShell 직접 인수 전달의 -D 옵션 해석 오류는 bash에서 인수를 인용해 정정했다. 실제 Alpaca 호출 성공으로 세지 않는다.
