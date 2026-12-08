# Alpaca 뉴스·시장 원본 캡처 계약

기준일 2026-12-08. [원본 명세](../references/shockgraph-us-fintech-priority-spec-2026-12-03.md) §3.1/3.2/4/7의 수집·계산 단계다. 공급원 재선정이 아니다. Java `com.fitmeet.daily`가 소유하며 Python 연구용 수집기를 사용자용 API로 복원하지 않는다.

## 외부 계약과 실제 의미

- [Alpaca News](https://docs.alpaca.markets/us/reference/news-3): `/v1beta1/news`, 종목/시각 범위, 본문 포함, 모든 next_page_token 순회. 기사의 원래 발행 시각과 수정 시각을 별도로 보존한다. 과거 발행 기사의 수정은 새 발행 소식으로 바꾸지 않는다.
- [주식 일봉](https://docs.alpaca.markets/us/reference/stockbars): `/v2/stocks/bars`, `1Day`, 명시적인 sip/iex·raw/split/all과 asof 날짜. 날짜 경계는 뉴욕 현지 자정을 UTC로 변환하고 마지막 날 다음 자정 직전까지다. 서버가 기본값을 결정하게 두지 않는다.
- [거래일](https://docs.alpaca.markets/us/v1.4.2/reference/getcalendar-1): `/v2/calendar`의 실제 open/close를 사용한다. 평일 추정으로 휴일/조기 폐장을 생성하지 않는다. 종목 UUID도 같은 Trading API에서 확인한다. 거래/계좌/주문 API는 호출하지 않는다.
- [집계 FAQ](https://docs.alpaca.markets/us/docs/market-data-faq): 일봉 가격과 거래량의 체결 반영 규칙이 다르다. 장외 체결이 일봉 거래량에 포함될 수 있다. `ALPACA_1DAY_CLOSE`, `ALPACA_1DAY_VOLUME_INCLUDES_EXTENDED_HOURS`를 저장하며 일봉 종가를 주거래소 공식 경매 종가나 거래량을 정규장 전용 거래량으로 표현하지 않는다. 장후 수집 시점에 따라 거래량이 수정될 수 있으므로 동일 시점 정책의 저장본을 비교한다.

키는 `ALPACA_API_KEY_ID`, `ALPACA_API_SECRET_KEY` 환경 변수다. 기존 AI 저장소 GitHub Secrets의 **이름**을 재사용한다. 키를 CLI 인수·manifest·오류·출력·문서에 저장하지 않는다. GitHub Secrets는 로컬에서 값을 읽어오는 저장소가 아니다. 운영 수집 전달/권한 연결은 아직 미구현이다.

## 저장/재실행

`alpaca-daily-capture-v1` manifest: fixture 여부, scope(종목 UUID/유효 시작일/기간/feed/adjustment/paper·live), 원본 페이지의 endpoint/fetchedAt/rawSha256/rawKey, 정규화 calendar/bars/news, 가격/거래량 기준, inputSha256.

원본은 SEC `.html`과 분리한 `<sha앞2자>/<sha>.json`이다. 기존 바이트를 덮어쓰지 않고 해시 불일치/손상을 거부한다. 전체 캡처 성공 후에만 manifest를 기록한다. 실패 전 저장된 원본은 공개 결과가 아니며 후속 manifest가 없으면 생성 입력으로 쓰지 않는다. 디렉터리는 비공개 보관 위치를 지정한다.

inputSha256에는 스코프·거래일·정렬한 가격 값·기사 contentSha256 목록이 들어간다. fetch 시각/원본 JSON 서식/동일 decimal의 scale만 달라진 경우 새 생성 입력으로 만들지 않는다. 기사 본문·제목·출처·기호·가격 값이 바뀌면 새 입력이다. 별도의 manifestSha256은 원본 관측 이력과 시각까지 포함한다. 이 단계에는 생성 작업 DB 유일 제약/lease가 아직 없다.

뉴스 canonical URL은 추적 파라미터/fragment를 제거하되 기사 식별 query는 유지한다. HTML script/style은 근거에서 제외한다. 기사 contentSha256은 정규화 필드로 재검산한다. 한 캡처 중 같은 기사 ID의 다른 본문 버전, 반복 token, 페이지/바이트 예산 초과는 부분 성공 대신 실패다. 미래 수정본·다른 종목·비정상 일봉/JSON도 거부한다.

## 수치와 시각

MarketMetrics의 등락률은 `(현재 종가−직전 거래일 종가)/직전 종가×100`, 거래량 배수는 `현재 거래량×20/직전20세션 거래량 합계`다. BigDecimal, 소수6자리 HALF_UP으로 계산하며 화면 표시 반올림은 별도로 한다. 가격 비교로 UP/DOWN/FLAT을 정하고 뉴스의 긍부정으로 가격 방향을 만들지 않는다.

현재 세션/공급 지연이 끝나지 않음, 누락, 0 분모, 이전20개 표본 부족은 null과 사유다. 같은 캡처에서 feed/조정/종목 UUID/중복 버전이 섞이면 거부한다. 이전 세션 누락을 더 오래된 가격으로 대체하지 않는다. SPCX는 현재 발행인의 2026-06-12 유효 시작 경계를 요구한다. UUID 실자료 확인은 별도 인수다.

현재 단계에서 거래량은 수집 시점의 일봉 값이다. 장후 종료 전 캡처를 하루 최종 거래량이라고 단정하지 않는다. 자동화의 최종 수집 시각/수정본 정책과 staleness 노출은 Daily 생성/API 단계의 인수 조건이다.

## 검증된 이미지의 실행 경로

같은 bootJar의 `NewsCaptureMain`을 Spring DB 시작 없이 실행할 수 있다. ECR 검증 후 사용할 형태:

```sh
docker run --rm --entrypoint java \
  --env-file /비공개/Alpaca.env -v /비공개/뉴스원본:/captures \
  검증된이미지@sha256:고정digest \
  -Dloader.main=com.fitmeet.daily.NewsCaptureMain -cp /app/app.jar \
  org.springframework.boot.loader.launch.PropertiesLauncher \
  CAMT 확인한종목UUID - 2026-11-01 2026-12-07 \
  2026-12-06T21:00:00Z 2026-12-08T01:00:00Z sip split /captures paper
```

위는 실행 계약이며 실제 Alpaca 호출 성공 기록이 아니다. `fixture=true`는 시험 자료에 명시한다. 출력은 해시/건수만 포함한다. 운영 import는 신뢰하지 않는 manifest를 그대로 DB에 넣지 않고 원본 해시·스코프·정규화·이용 설정을 재검증해야 한다. import 자체는 후속 구현이다.

## 남은 전체 범위

V8 뉴스/시세 저장·원본 재검증, 뉴스용 적격 근거의 하이브리드 검색, 숫자 fact/근거 claim 계약, Gemini 요약·등락 설명·반대 근거·기간 검증, 입력 재사용/수정 revision/승인, 공개 GET/웹, 기존 키의 실제 운영 수집 전달 및 반복 자동 실행이 남아 있다. 해당 기능을 이 수집 단계로 대체하지 않는다. [금요일 실행 카드](../news-market-release-2026-12-11.md)를 따른다.
