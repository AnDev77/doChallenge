# 2026-12-01 Java 전용 이미지 보충

공개 브리핑은 Java 승인 결과만 읽는다. provider 전환이나 Python 브리핑 서버 설정은 필요 없다. 고정 SSM v1의 Compose 해시를 보존하기 위해 Compose의 과거 provider 항목은 남겨두며 새 앱은 무시한다. 배포용 Python 스크립트는 계속 사용한다. 실제 자료 생성/승인 검증은 모델/SEC 설정과 승인 데이터가 준비된 뒤 별도로 수행한다.

# 첫 설정과 반복 운영 배포

2026-11-30. 연구·예측은 첫 배포 범위에서 제외한다. 기존 EC2 한 대의 단일 API와 MySQL·Redis·Nginx를 사용한다. 별도 EC2 후보 Compose는 필수 경로가 아니다.

## 운영 흐름

`Build and publish API image`: PR에서는 Java/Redis/JAR·배포 계약·격리 컨테이너를 검사한다. main push 또는 main 수동 실행에서만 검사한 **동일 이미지**를 ECR `shockgraph-java`에 올리고 `release-manifest/release.json`을 90일 보관한다. 운영 서버는 건드리지 않는다.

`Deploy production API`: main의 수동 실행에서 digest와 source_revision을 입력한다. production 환경 제한, main에 포함된 커밋 검사, 고정 SSM 문서 v1·해시 검사 후 기존 API만 교체한다. helper는 SSM 문서에 포함한 승인 코드이며 EC2의 Compose SHA-256이 다르면 교체 전에 멈춘다. MySQL·Redis를 다시 시작하거나 서버에서 이미지를 빌드하지 않는다. 같은 EC2에서의 수집/배포는 기존 파일 잠금으로 직렬화한다.

## 계정 소유자가 최초 한 번 할 일

1. 이 PR의 최종 CI를 확인하고 main에 병합한다. 아래 APPROVED_SHA는 **병합된 main의 전체 40자리 SHA**로 지정한다. 초안 브랜치를 운영에 사용하지 않는다.
2. GitHub 저장소 Settings → Environments에서 `image-publish`, `production`을 만든다. 두 환경 모두 Deployment branches and tags → Selected branches and tags → Branch `main`만 허용한다. production의 required reviewer는 플랜에서 지원하면 사용한다. 장기 AWS 키는 등록하지 않는다. 최초 병합의 자동 게시 실행은 역할 변수 미등록으로 실패할 수 있으며, 아래 설정을 완료한 뒤 main 수동 실행으로 다시 게시한다.
3. 오하이오 CloudShell에서 기존 OIDC 공급자와 SSM 접속을 조회한다. 공급자가 없거나 노드가 Online이 아니면 출력으로 원인을 확인한 뒤 진행한다.

```bash
aws iam get-open-id-connect-provider --open-id-connect-provider-arn arn:aws:iam::941490574871:oidc-provider/token.actions.githubusercontent.com --query '{Url:Url,Audience:ClientIDList}'
aws ssm describe-instance-information --region us-east-2 --filters Key=InstanceIds,Values=i-00100b73b3175c390 --query 'InstanceInformationList[*].[InstanceId,PingStatus,AgentVersion]' --output table
```

OIDC audience는 `sts.amazonaws.com`이어야 한다. 템플릿의 sub는 저장소의 immutable owner/repository ID 형식을 사용한다. 기존 probe가 사용하는 실제 sub 형식과 다른 경우 IAM 조건을 넓히지 말고 확인한다. SSM Agent는 ENV_VAR 보간을 지원하는 3.3.2746.0 이상이어야 한다.

4. CloudShell에서 승인된 소스를 내려받아 인프라를 만든다. 저장소를 공개로 읽을 수 없으면 GitHub에 인증된 관리 단말에서 같은 명령을 실행한다. ZIP 업로드는 필요 없다.

```bash
(
set -eu
git clone https://github.com/AnDev77/doChallenge.git shockgraph-release-setup
cd shockgraph-release-setup
export APPROVED_SHA=여기에_병합된_전체_SHA
git checkout --detach "$APPROVED_SHA"
python3 -B deploy/production_release.py stack > /tmp/shockgraph-production-stack.json
aws cloudformation validate-template --region us-east-2 --template-body file:///tmp/shockgraph-production-stack.json
aws cloudformation deploy --region us-east-2 --stack-name shockgraph-production-release --template-file /tmp/shockgraph-production-stack.json --parameter-overrides InstanceId=i-00100b73b3175c390 Ec2RoleName=ShockGraphEc2Role --capabilities CAPABILITY_IAM
aws cloudformation describe-stacks --region us-east-2 --stack-name shockgraph-production-release --query 'Stacks[0].Outputs[*].[OutputKey,OutputValue]' --output table
aws ssm describe-document --region us-east-2 --name ShockGraph-DeployProductionV1 --document-version 1 --query 'Document.[Status,HashType,Hash]' --output text
)
```

새 ECR(IMMUTABLE·삭제 시 Retain), GitHub 게시/배포 역할 둘, 고정 SSM 문서를 만들고 기존 EC2 역할에 해당 저장소 pull 권한을 추가한다. 서버와 API는 이 명령으로 교체되지 않는다. SSM 문서 내용 변경 시 v1 해시를 조용히 바꾸지 말고 새 이름/버전과 검토 절차로 갱신한다. CloudFormation 실패 시 `describe-stack-events`의 첫 실패 이유를 확인하고 재실행한다. ECR 저장·이미지 검사 등에 AWS 요금이 발생할 수 있다.

5. GitHub Environment의 **Variables**에 등록한다.

| 환경 | 변수 | 값 |
|---|---|---|
| image-publish | AWS_IMAGE_PUBLISH_ROLE_ARN | 스택 PublishRoleArn |
| production | AWS_PRODUCTION_DEPLOY_ROLE_ARN | 스택 RunRoleArn |
| production | EC2_INSTANCE_ID | i-00100b73b3175c390 |
| production | AWS_PRODUCTION_DOCUMENT_SHA256 | Active / Sha256 다음의 64자리 해시 |
| production | API_PUBLIC_ORIGIN | 실제 API의 https://호스트 (경로·끝 슬래시 없음) |
| production | WEB_PUBLIC_ORIGIN | 실제 웹의 https://호스트 (예: https://shockgraph-web.vercel.app) |

6. EC2 → shockgraph-api → Connect → Session Manager에서 한 번 서버 배포 파일을 맞춘다. API 교체 전 DB 백업과 복원 가능 여부를 확인한다. `~/doChallenge/deploy/.env`의 실제 비밀값을 출력하거나 채팅으로 보내지 않는다. 아래 파일에 미커밋 변경이 있으면 diff 확인 후 반영 여부를 결정한다.

```bash
(
set -eu
umask 077
cd /home/ubuntu/doChallenge
git fetch origin main
export APPROVED_SHA=CloudShell에서_사용한_동일한_SHA
git cat-file -e "$APPROVED_SHA^{commit}"
git diff --exit-code -- deploy/compose.yaml deploy/image_release.py
git diff --cached --exit-code -- deploy/compose.yaml deploy/image_release.py
backup_dir=$(mktemp -d /home/ubuntu/shockgraph-backup.XXXXXXXX)
cp deploy/.env "$backup_dir/deploy.env"
docker exec deploy-mysql-1 sh -c 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump -uroot --single-transaction --routines --events --triggers --no-tablespaces "$MYSQL_DATABASE"' > "$backup_dir/database.sql"
test -s "$backup_dir/database.sql"
git restore --source "$APPROVED_SHA" -- deploy/compose.yaml deploy/image_release.py
docker ps --format 'table {{.Names}}\t{{.Status}}'
aws --version
docker compose version
)
```

기존 Compose 프로젝트 `deploy`의 api/mysql/redis/nginx와 healthy API가 있어야 한다. Python3·AWS CLI·Docker Compose up --wait가 필요하다. .env에 API_IMAGE가 없더라도 첫 SSM 배포는 manifest 이미지를 주입한다. 첫 배포 성공 전 일반 `docker compose up`을 실행하지 않는다. 새 설치 또는 Blue/Green 스택에는 이 절차를 적용하지 않는다. 이 단계는 최초 서버 설치·DB 초기화 기능이 아니다.

## 평소 배포와 복귀

1. Actions → **Build and publish API image** → Run workflow → main. 전체 성공을 확인한다.
2. 실행 Artifacts → release-manifest에서 release.json을 연다. `image`의 @ 뒤 digest와 `revision`을 확인한다.
3. Actions → **Deploy production API** → Run workflow → main → image_digest와 source_revision 입력 → 실행한다.
4. SSM 성공 후 public HTTPS/QQQ·SPY 조회/CORS 단계까지 통과해야 자동 인수 성공이다. 회원가입 실메일 수신·로그인·WSS 채팅·CAMT 승인 결과는 별도 브라우저 인수로 확인한다. HTTP 200만으로 ready를 주장하지 않는다.
5. 복귀하려면 이전 성공 실행의 release.json에서 digest와 revision을 그대로 넣어 같은 Deploy workflow를 실행한다. 오래된 실행의 아티팩트가 만료되기 전에 릴리스 기록을 보관하고 운영/복귀 digest는 ECR 수명주기 삭제에서 제외한다.

API health·이미지 ID·Nginx 검사 실패는 기존 helper가 이전 이미지 복귀를 시도한다. 외부 HTTPS/CORS 단계 실패는 배포 실패로 남고 자동 복귀하지 않는다. 원인과 현재 서버 상태를 확인해 이전 digest로 수동 복귀한다. SSM timeout도 서버 명령 중단을 뜻하지 않으므로 CommandId 완료 상태 확인 전 재실행하지 않는다. 단일 API 교체에는 짧은 중단이 있고, 이미지 복귀는 Flyway DB 변경을 되돌리지 않는다.

로컬 직접 게시도 `python3 deploy/image_release.py publish --output release.json` / `deploy --host shockgraph-prod --release release.json`으로 가능하다. 로컬 AWS 프로필에는 별도 ECR 게시 권한이 필요하며 CI OIDC 역할을 로컬 로그인 역할로 바꾸지 않는다. SSH 호스트 별칭은 기존 image-release.md 절차를 따른다.

## 검증과 남은 외부 작업

신규 계약 시험은 입력 거부·문서/해시 고정·호출 정체성·실패·유한 재시도·IAM 분리·포함 helper의 Python 구문·Compose 해시 검사를 확인한다. 실제 AWS 생성, EC2 교체, 외부 HTTPS·메일 인수는 계정 연결 이후 확인한다. 현재 Windows에서 Linux 전용 시험을 성공으로 기록하지 않는다.
