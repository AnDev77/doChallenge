[CmdletBinding()]
param([switch]$BuildImage)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Get-Command java,docker -ErrorAction Stop | Out-Null
& docker info --format '{{.OSType}}' | Out-Host
if ($LASTEXITCODE -ne 0) { throw 'Start Docker Desktop with its Linux engine before local validation.' }
$compose = @('compose','-p','shockgraph-local-validation','-f',(Join-Path $repo 'deploy/search/compose.yaml'),'-f',(Join-Path $PSScriptRoot 'compose.yaml'))
& docker @compose config --quiet
if ($LASTEXITCODE -ne 0) { throw 'Local Compose validation failed.' }
& docker @compose up -d --wait --wait-timeout 300
if ($LASTEXITCODE -ne 0) { throw 'Local Redis/OpenSearch startup failed; inspect the isolated containers.' }
$previousRedis = $env:REDIS_TEST_HOST
$previousSearch = $env:OPENSEARCH_TEST_URL
try {
    $env:REDIS_TEST_HOST = '127.0.0.1'
    $env:OPENSEARCH_TEST_URL = 'http://localhost:19200'
    & (Join-Path $repo 'gradlew.bat') -p $repo test opensearchTest bootJar --no-daemon
    if ($LASTEXITCODE -ne 0) { throw 'Local Java or actual search tests failed.' }
    foreach ($task in @('test','opensearchTest')) {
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
        Write-Host "$task : $total tests, no failures/errors/skips"
    }
    if ($BuildImage) {
        & docker build -f (Join-Path $repo 'deploy/Dockerfile') -t shockgraph-api:local-validation $repo
        if ($LASTEXITCODE -ne 0) { throw 'Local image build failed.' }
    }
} finally {
    $env:REDIS_TEST_HOST = $previousRedis
    $env:OPENSEARCH_TEST_URL = $previousSearch
}
# Keep the local containers for the next run. This script never touches production or removes volumes.
