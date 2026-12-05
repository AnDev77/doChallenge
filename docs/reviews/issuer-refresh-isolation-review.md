# 기업별 자동 갱신 실패 격리

기준일: 2026-12-05 KST. PR #54의 `6b64b34525a471d21008c2647ca9c9ec8c659daf` 위에서 수행한 로컬 후속 수정이다. 첫 CAMT·SPCX 콘텐츠의 실제 품질·승인·공개 기준은 유지한다.

## 이전 상태와 수정

`InsightRefreshRunner`는 두 기업의 수집과 전체 PENDING 청크 준비 검사를 기업별 try/catch 밖에서 수행했다. 따라서 CAMT의 SEC 다운로드 IOException 또는 손상 청크가 SPCX 처리까지 중단시킬 수 있었다. 기존 실패 격리 시험은 문서 선택 이후 오류만 다뤘다.

- `InsightRefreshRunner`: 한 기업씩 수집 → 해당 기업의 청크 준비 → 문서 선택 → 색인 재사용/구축 → 초안 생성을 수행한다. IOException과 RuntimeException은 해당 기업을 FAILED로 기록하고 다음 기업을 시도한다. 실패한 기업의 과거 초안을 대신 생성하지 않는다. 하나라도 실패하면 전체 작업도 실패한다.
- `KeywordReadinessService`: 종목 조건을 SQL에 바인딩하는 `markPendingReady(String, int)`를 추가했다. 기존 전체 처리 메서드는 유지하고 무결성 검사 코드는 공유한다. 각 공개 진입점의 트랜잭션은 손상 청크가 있으면 그 배치의 준비 상태 갱신을 롤백한다.
- `InterruptedException`: 취소를 일반 기업 오류로 흡수하지 않고 즉시 호출자에게 전파한다. 다음 기업이나 추가 유료 생성은 시작하지 않는다.
- 보고서의 필드 계약은 유지한다. `newDocumentVersions`는 성공적으로 반환한 collect 호출의 저장 건수 합계다. 실패한 collect 안에서 부분 저장된 건수는 이 수치에 포함되지 않으므로 전체 DB 증가량으로 해석하지 않는다.

운영 자동화 활성화나 승인·공개 변경은 없다. 사용자 요청의 doChallenge 중심 후속 작업이며 Python 연구와 웹 코드는 수정하지 않았다.

## 시험과 현재 검증 상태

구현 전 회귀 시험을 추가했지만 실행 차단으로 실패 재현을 관측하지는 못했다.

1. `InsightRefreshRunnerTest.collectionFailureDoesNotPreventOtherIssuerOrUseStaleDrafts`: 첫 기업의 IOException 이후 두 번째 기업을 수집·생성하며 실패 기업의 문서를 선택하지 않는지 확인한다.
2. `readinessFailureIsScopedAndDoesNotPreventOtherIssuer`: 기업 청크 준비 오류가 다른 기업 생성을 막지 않는지 확인한다.
3. `interruptionStopsRefreshInsteadOfStartingAnotherPaidRun`: 취소 시 한 번의 수집 시도만 하고 후속 서비스를 호출하지 않는지 확인한다.
4. `EvidenceRetrieverTest.issuerReadinessDoesNotInspectOrPromoteOtherIssuersCorruptChunks`: H2에서 손상 CAMT는 PENDING으로 남고 정상 SPCX만 준비되는지 확인한다. 기존 Spring 트랜잭션 롤백 시험에도 새 종목별 진입점을 추가했다.

`git diff --check` 통과. 최초 에이전트 실행은 Gradle 다운로드의 `SocketException: Permission denied: getsockopt`와 일반 권한 재실행 정책으로 막혔다. 이후 사용자가 일반 PowerShell에서 집중 검증을 실행했다. 2026-12-05 13:00:07 KST에 갱신된 XML 두 개를 직접 확인했으며 `InsightRefreshRunnerTest` 8개와 `EvidenceRetrieverTest` 6개, 합계 14개 모두 실패·오류·생략 0이다. 새 회귀 4개와 종목별 트랜잭션 롤백 검사도 이 결과에 포함된다. 전체 Java 시험·이번 변경의 JAR·실제 Redis/OpenSearch·Docker·원격 CI는 여전히 미검증이다. Docker 연결 재확인도 엔진 named pipe 없음으로 실패했다. 이전 main과 PR #54의 과거 검증 결과를 이번 변경의 결과로 대신하지 않으며 전체 로컬 검증 전 commit/push하지 않았다.

## 재개 절차와 사용자 점검

집중 검증은 위 XML 결과로 확인했다. Docker Linux 엔진 준비 후 `deploy/local/verify.ps1` 또는 Ubuntu의 `deploy/local/verify.sh`로 전체 로컬 검증한다. 성공한 다음 기존 PR #54 브랜치에 commit/push하고 원격 CI를 확인한다. 실제 운영 장애 주입·SEC/Gemini 호출은 이 회귀 검증에 포함하지 않는다.

## Learner's High 대조

원본 p.12의 장애·시험 구분 질문을 기업별 오류 경계와 회귀 사례로 연결했다. p.6 정합성은 종목별 준비 배치의 트랜잭션 유지에 적용했다. 집중 14개 통과는 모의 수집/모델과 H2 검증이며 실제 운영 장애 복구·실모델 품질은 미검증이다. 원본이 이 금융 서비스의 기업별 처리 설계를 제시했다는 뜻은 아니다.

## 후속 전체 검증 — 2026-12-05

Docker Linux 엔진 연결 후 비실적 공시 선택 수정과 함께 Java 전체205개/실제 OpenSearch4개, 실패·오류·생략0을 확인했다. 인프라 계약5개와 실행 JAR·로컬 Docker 이미지 빌드도 통과했다. 위 13:00 집중 검증 시점의 전체 미검증 조건은 이 실행으로 보완됐다. 원격 CI와 실제 운영/내용 검토는 별도다. 상세 코드와 로그·이미지 ID는 [리뷰 반영 검증](pr54-review-fixes-review.md)을 따른다.
