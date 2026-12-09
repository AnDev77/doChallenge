# GitHub 없이 로컬에서 개발·검증하기

2026-12-09 KST. 같은 Java 소스와 기존 웹 체크아웃으로 개발을 계속한다. 운영 키·운영 DB·원격 저장소 접근은 이 검증의 전제가 아니다. GitHub API/Actions/운영 배포는 실행하지 않는다.

## 전체 검증

Ubuntu의 Docker가 실행된 상태에서 저장소의 `deploy/local/verify.sh`를 실행한다. Windows PowerShell 예시:

```powershell
wsl -d Ubuntu -- bash '/mnt/c/Users/안광욱/.codex/worktrees/daily-news/doChallenge/deploy/local/verify.sh'
```

격리 MySQL8.4·Redis·OpenSearch를 기동하고 Java21 전체 시험·실제 MySQL/검색 시험·실행 JAR·Docker 이미지 빌드를 수행한다. 모두 통과해야 `LOCAL_VALIDATION_PASSED`다. mysqlTest는 환경이 없으면 skip하지 않고 실패한다. 일반 test는 이 별도 태그를 제외한다. 시험용 DB/비밀번호는 이 loopback 로컬 환경 전용이며 운영 설정으로 복사하지 않는다.

## 진행 확인

로그는 `build/local-validation.log`, 테스트는 `build/reports/tests/test`, `mysqlTest`, `opensearchTest`다. PowerShell에서 로그를 계속 볼 수 있다.

```powershell
Get-Content 'C:\Users\안광욱\.codex\worktrees\daily-news\doChallenge\build\local-validation.log' -Tail 30 -Wait
```

컨테이너 상태는 Ubuntu에서 다음처럼 읽는다. 명령은 상태만 조회하며 볼륨을 삭제하지 않는다.

```sh
docker compose -p shockgraph-local-validation -f deploy/search/compose.yaml -f deploy/local/compose.yaml ps
docker stats --no-stream shockgraph-local-validation-mysql-1 shockgraph-local-validation-redis-1 shockgraph-local-validation-opensearch-1
```

웹은 기존 shockgraph-web에서 `npm run check`, `npm test`, `npm run build`, `npm run verify:dist`, `npm run test:browser`로 검증한다. 합성 자료는 시험 전용이며 실제 Alpaca 뉴스나 유료 Gemini 성공으로 표시하지 않는다. 사용자 화면의 가짜 공개 fallback을 추가하지 않는다.

## 이력 보존과 다음 단계

기존 Java/웹/AI 전체 Git 이력은 작업 공간 outputs의 `*-pre-local-20261209.bundle` 세 개에 보존했고 git bundle verify를 통과했다. 현재 변경은 로컬 기능 branch에 commit한다. GitHub가 다시 열려도 사용자 지시 전 원격 게시·Actions·배포를 자동 재개하지 않는다. 실자료 승인·배포 인수는 로컬 성공과 별도다.

## 증분 뉴스와 운영 프로필 추가 확인
표준 verify.sh는 newsSystemTest에서 실제 MySQL+OpenSearch 뉴스 복구도 검사한다. 이어서 bash deploy/local/verify-news-production.sh로 별도 로컬 DB·동일 이미지의 prod 프로필을 검증한다. 실제 AWS 검증으로 표시하지 않는다. 자세한 설정/상태/복구: ../../docs/daily/incremental-news-runbook.md.
