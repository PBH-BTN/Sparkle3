---
name: docker-full-test-suite
description: >-
  Spin up ephemeral TimescaleDB (PostgreSQL 18) and Redis containers in Docker
  Desktop and run the complete Sparkle 3 test suite, including Flyway
  migrations, PostgreSQL mapper/service integration tests, and Redis
  integration tests. Use when verifying database migrations, SQL queries, Redis
  integrations, or when asked to run the full test suite against real services.
---

# Docker Full Test Suite (Sparkle 3)

Run the full Sparkle 3 backend test suite — including all `@EnabledIfEnvironmentVariable`-gated PostgreSQL 18 + TimescaleDB and Redis integration tests — using isolated, disposable Docker containers bound only to `127.0.0.1`.

## Required Environment Variables

The integration tests in `src/test/java` are enabled by these environment variables:

| Variable | Purpose | Value |
| --- | --- | --- |
| `SPARKLE_FLYWAY_TEST_URL` | PostgreSQL/TimescaleDB JDBC URL (DB name **must** contain `test`) | `jdbc:postgresql://127.0.0.1:55432/sparkle_test` |
| `SPARKLE_FLYWAY_TEST_USER` | Superuser/role with `CREATEDB` | `postgres` |
| `SPARKLE_FLYWAY_TEST_PASSWORD` | Ephemeral container password (never commit real passwords) | `<random-ephemeral>` |
| `SPARKLE_FLYWAY_TEST_ALLOW_DESTRUCTIVE` | Opt-in flag for creating/dropping disposable test databases | `true` |
| `SPARKLE_BTN_VOLUME_TEST_REDIS_PORT` | Redis port for `FlywayMigrationIntegrationTest` IP tag / volume tests | `56379` |
| `SPARKLE_EXPORT_TEST_REDIS_PORT` | Redis port for `ExportDownloadIntegrationTest` | `56379` |

## Windows PowerShell Runbook

Run the following script from the repository root (`d:\IdeaProjects\Sparkle3`). Always tear down the temporary containers in `finally`.

```powershell
# Note: Use Continue so PowerShell 5.1 does not abort on benign stderr from docker CLI
$ErrorActionPreference = 'Continue'

# Keep Docker Desktop startup, container run, and Gradle tests in the SAME shell session
# because Windows agent sandboxes may terminate child processes when a command exits.

# 1. Ensure Docker Desktop daemon is running
docker info --format '{{.ServerVersion}}' *> $null
if ($LASTEXITCODE -ne 0) {
    $dockerBin = Get-Command docker -ErrorAction SilentlyContinue
    $candidates = @(
        'C:\Program Files\Docker\Docker\Docker Desktop.exe',
        "$env:LOCALAPPDATA\Programs\DockerDesktop\Docker Desktop.exe",
        "$env:LOCALAPPDATA\Docker\Docker Desktop.exe"
    )
    if ($dockerBin) {
        $candidates = @(
            (Join-Path (Split-Path (Split-Path (Split-Path $dockerBin.Source -Parent) -Parent) -Parent) 'Docker Desktop.exe')
        ) + $candidates
    }
    $dockerExe = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
    if ($dockerExe) {
        Start-Process -FilePath $dockerExe
    } else {
        throw 'Docker daemon is not running and Docker Desktop executable was not found.'
    }
    $deadline = (Get-Date).AddSeconds(90)
    do {
        Start-Sleep -Seconds 3
        docker info --format '{{.ServerVersion}}' *> $null
    } while ($LASTEXITCODE -ne 0 -and (Get-Date) -lt $deadline)
    if ($LASTEXITCODE -ne 0) {
        throw 'Timed out waiting for Docker Desktop daemon to become ready.'
    }
}

# 2. Generate ephemeral credentials & container names
$tsdbName = 'sparkle3-test-tsdb'
$redisName = 'sparkle3-test-redis'
$pgPort = 55432
$redisPort = 56379
$pgPassword = [Guid]::NewGuid().ToString('N')

docker rm -f $tsdbName $redisName *> $null

try {
    # 3. Start TimescaleDB (PostgreSQL 18) and Redis bound to loopback only
    docker run -d --name $tsdbName `
        -p "127.0.0.1:${pgPort}:5432" `
        -e POSTGRES_DB=sparkle_test `
        -e POSTGRES_USER=postgres `
        -e "POSTGRES_PASSWORD=$pgPassword" `
        timescale/timescaledb:latest-pg18 | Out-Null

    docker run -d --name $redisName `
        -p "127.0.0.1:${redisPort}:6379" `
        redis:7-alpine | Out-Null

    # 4. Wait until both services are healthy
    $deadline = (Get-Date).AddSeconds(60)
    do {
        Start-Sleep -Seconds 2
        docker exec $tsdbName pg_isready -U postgres -d sparkle_test *> $null
        $pgReady = ($LASTEXITCODE -eq 0)
        $redisPing = docker exec $redisName redis-cli ping 2>$null
        $redisReady = ($redisPing -match 'PONG')
    } while ((-not ($pgReady -and $redisReady)) -and (Get-Date) -lt $deadline)

    if (-not ($pgReady -and $redisReady)) {
        throw "Test services failed readiness check (pgReady=$pgReady, redisReady=$redisReady)"
    }

    # 5. Export test environment variables and run Gradle tests
    $env:SPARKLE_FLYWAY_TEST_URL = "jdbc:postgresql://127.0.0.1:${pgPort}/sparkle_test"
    $env:SPARKLE_FLYWAY_TEST_USER = 'postgres'
    $env:SPARKLE_FLYWAY_TEST_PASSWORD = $pgPassword
    $env:SPARKLE_FLYWAY_TEST_ALLOW_DESTRUCTIVE = 'true'
    $env:SPARKLE_BTN_VOLUME_TEST_REDIS_PORT = "$redisPort"
    $env:SPARKLE_EXPORT_TEST_REDIS_PORT = "$redisPort"

    .\gradlew.bat test --no-daemon
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle test suite failed with exit code $LASTEXITCODE"
    }
}
finally {
    # 6. Always remove disposable containers and clear sensitive env vars
    docker rm -f $tsdbName $redisName *> $null
    Remove-Item Env:SPARKLE_FLYWAY_TEST_PASSWORD -ErrorAction SilentlyContinue
}
```

## Targeted Integration Test Runs

When iterating on a specific migration or mapper test, pass `--tests`:

```powershell
.\gradlew.bat test --tests "com.ghostchu.btn.sparkle.autoconfig.FlywayMigrationIntegrationTest" --no-daemon
```

## Notes & Guardrails

- Never use H2 to validate PostgreSQL or TimescaleDB SQL.
- Always bind published ports to `127.0.0.1` so ephemeral test services are not exposed to the LAN.
- Always use a fresh disposable database name containing `test`; never point `SPARKLE_FLYWAY_TEST_URL` at a real or production database.
- Never hardcode or commit real database passwords in scripts, docs, or tests.
- Report the final JUnit counts (`tests`, `passed`, `failed`, `skipped`) by inspecting `build/test-results/test/*.xml` so skipped tests are never mistaken for executed integration tests.
