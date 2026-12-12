[CmdletBinding()]
param([switch]$BuildImage, [switch]$UseContainer, [string]$DockerContext = 'desktop-linux')
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Get-Command docker -ErrorAction Stop | Out-Null
if (-not $UseContainer) { Get-Command java -ErrorAction Stop | Out-Null }
$engine = & docker --context $DockerContext info --format '{{.OSType}}'
if ($LASTEXITCODE -ne 0 -or "$engine".Trim() -ne 'linux') { throw 'Start Docker Desktop with its Linux engine before local validation.' }
$compose = @('--context',$DockerContext,'compose','-p','shockgraph-local-validation','-f',(Join-Path $repo 'deploy/search/compose.yaml'),'-f',(Join-Path $PSScriptRoot 'compose.yaml'))
& docker @compose config --quiet
if ($LASTEXITCODE -ne 0) { throw 'Local Compose validation failed.' }
& docker @compose up -d --wait --wait-timeout 300
if ($LASTEXITCODE -ne 0) { throw 'Local MySQL/Redis/OpenSearch startup failed; inspect the isolated containers.' }
$previousRedis = $env:REDIS_TEST_HOST
$previousSearch = $env:OPENSEARCH_TEST_URL
$previousMySql = $env:MYSQL_TEST_URL
try {
    $env:REDIS_TEST_HOST = '127.0.0.1'
    $env:OPENSEARCH_TEST_URL = 'http://localhost:19200'
    $env:MYSQL_TEST_URL = 'jdbc:mysql://127.0.0.1:13306/shockgraph_local_verify?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
    $gradleTasks = @('test','mysqlTest','opensearchTest','bootJar','--rerun-tasks','--no-daemon')
    if ($UseContainer) {
        Get-Command tar -ErrorAction Stop | Out-Null
        $archive = Join-Path $repo 'build/local-validation-source.tar'
        New-Item -ItemType Directory -Path (Split-Path $archive) -Force | Out-Null
        # Only build inputs; no .git, .env, host credentials or previous build outputs.
        & tar -C $repo -cf $archive gradlew build.gradle settings.gradle gradle.properties gradle src
        if ($LASTEXITCODE -ne 0) { throw 'Could not package local build inputs.' }
        & docker --context $DockerContext run --rm --network host --memory 3g --cpus 2 `
            -e REDIS_TEST_HOST -e OPENSEARCH_TEST_URL -e MYSQL_TEST_URL `
            -v "${repo}:/workspace" -v shockgraph_local_gradle_cache:/root/.gradle `
            -w /workspace eclipse-temurin:21-jdk bash deploy/local/container-verify.sh @gradleTasks
    } else {
        & (Join-Path $repo 'gradlew.bat') -p $repo @gradleTasks
    }
    if ($LASTEXITCODE -ne 0) { throw 'Local Java, MySQL or search tests failed.' }
    foreach ($task in @('test','mysqlTest','opensearchTest')) {
        $files = @(Get-ChildItem -LiteralPath (Join-Path $repo "build/test-results/$task") -Filter 'TEST-*.xml')
        if ($files.Count -eq 0) { throw "No results for $task" }
        $total = 0
        foreach ($file in $files) {
            [xml]$xml = Get-Content -LiteralPath $file.FullName -Raw -Encoding utf8
            $suite = $xml.testsuite
            if ([int]$suite.failures -ne 0 -or [int]$suite.errors -ne 0 -or [int]$suite.skipped -ne 0) {
                throw "Failed or skipped suite: $($suite.name)"
            }
            $total += [int]$suite.tests
        }
        if ($total -eq 0) { throw "No executed tests for $task" }
        Write-Host "$task : $total tests, no failures/errors/skips"
    }
    if ($BuildImage) {
        & docker --context $DockerContext build -f (Join-Path $repo 'deploy/Dockerfile') -t shockgraph-api:local-validation $repo
        if ($LASTEXITCODE -ne 0) { throw 'Local image build failed.' }
    }
} finally {
    $env:REDIS_TEST_HOST = $previousRedis
    $env:OPENSEARCH_TEST_URL = $previousSearch
    $env:MYSQL_TEST_URL = $previousMySql
}
# Keep the local containers for the next run. This script never touches production or removes volumes.
