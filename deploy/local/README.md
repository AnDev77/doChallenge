# GitHub 없이 로컬에서 개발·검증하기

2026-12-09 KST. 같은 Java 소스와 기존 웹 체크아웃으로 개발을 계속한다. 운영 키·운영 DB·원격 저장소 접근은 이 검증의 전제가 아니다. GitHub API/Actions/운영 배포는 실행하지 않는다.

## 전체 검증

### Windows Docker Desktop — 2026-12-12 보완

Java 21을 선택한 PowerShell에서 저장소 루트를 기준으로 실행한다.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
.\deploy\local\verify.ps1 -BuildImage
```

Windows 진입점도 실제 MySQL 시험을 포함한다. 기본 Docker context는 `desktop-linux`이며 다른 연결은 `-DockerContext 이름`으로 지정한다. 전역 context를 바꾸지 않는다. 세 시험 작업을 매번 실행하고 실패·생략 또는 실행 수 0이면 실패한다. 시험용 환경 변수는 종료 시 복원한다.

이 PC의 Windows JDK21.0.6 실행에서는 HTTP 서버의 `Bad address: listen`과 JDBC 소켓 오류가 관찰됐다. 같은 격리 서비스를 Linux Java21에서 검증하려면 다음을 사용한다. Docker의 host networking 연결이 가능한 환경이 필요하며, 이 PC에서는 MySQL13306 연결을 확인했다. Windows 실패 기록과 Linux 결과를 구분한다.

```powershell
.\deploy\local\verify.ps1 -UseContainer -BuildImage
```

이 모드는 로컬 JDK 없이 Linux Java21 이미지·Gradle wrapper·전용 캐시 볼륨을 사용한다. 전달하는 환경 변수는 로컬 시험 주소 세 개뿐이다. Linux의 배포 구성 검사는 Python3.12 이상으로 실행하며 Windows의 파일 권한 시험 결과로 대체하지 않는다.

Gradle 설정·wrapper·src만 묶어 Linux 내부 임시 폴더에서 빌드한다. Windows 폴더에 대한 클래스 파일 반복 조회 지연을 피하며 .git/.env/호스트 자격 증명은 묶지 않는다. 실패한 경우에도 시험 보고서를 복사하고, 성공한 실행 JAR·합성 계약 자료도 저장소 build 아래로 보존한다. 임시 작업 폴더는 컨테이너 종료와 함께 사라진다.

GitHub의 `News ingestion reliability` 검사는 격리 MySQL과 로컬 HTTP 서버로 동일 경계를 확인한다. 원격 검사 실행은 PR 작업 요청 범위이며 배포·실자료 생성·승인과 별개다. 아래 12월 9일 로컬 전용 작업 이력은 당시 범위로 보존한다.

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
