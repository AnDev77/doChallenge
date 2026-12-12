# 2026-12-12 PR #62 수집 안정성 통합

목표: 열린 뉴스 공개 연결 PR #62에 기존 후속 브랜치의 HTTP 본문 제한·실제 MySQL 경쟁 수정(5c19efd)을 통합하고 현재 PC와 PR에서 재검증한다. 원래 공개 연결 커밋 d413026과 후속 브랜치의 선행 커밋48f64c7의 트리가 같음을 확인했다.

완료 기준: Java21 전체 시험, 실제 Redis·MySQL3개·OpenSearch5개, 실행 JAR·Docker 이미지, 배포 스크립트 회귀를 확인한다. Windows 검증 진입점에 MySQL을 연결하고 PR에 HTTP/MySQL 검사와 실행 증거를 추가한다. 원격 검사 실패·취소는 로컬 성공으로 대체하지 않는다.

중간 상태: main의 Alpaca 수집·시장 수치 계산은 PR #61로 병합됐다. PR #62는 열려 있으며 검토 댓글은 없다. 기존 CI는 일부 성공, 다수 취소 상태다. 12월11일 뉴스 공개 인수 기한은 지났으며 실제 Alpaca/Gemini·공개·정기 운영 성공으로 표시하지 않는다.

남은 외부 조건: 실제 공급자·모델·공개 인수, 검증된 이미지 배포. 이번 작업은 운영 비밀값·운영 DB 접근을 요구하지 않는다. checkpoint/CAS·영속 색인 작업은 별도 브랜치에 있으며 이번 안정성 통합 범위에 넣지 않는다.

최종 결과는 [안정성 리뷰](../reviews/local-news-ingestion-reliability-review.md)의 12월12일 기록에서 확인한다.

종료 근거: Windows의 간헐적 HTTP/JDBC 소켓 실패와 Python/POSIX 차이를 기록했다. 최종 PowerShell 컨테이너 경로에서 Linux Java298·실제 MySQL3·OpenSearch5·Redis11(전체에 포함) 모두 실패/오류/생략0, 실행 JAR·Docker 이미지 성공. Linux Python3.12의 배포 구성70개도 통과했다. 원격 CI는 새 head checks로 판정한다. 이번 결과는 안정성 통합의 로컬 완료이며 실제 뉴스/모델·배포·공개 인수 완료가 아니다.
