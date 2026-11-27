# Windows PowerShell validation — isolated local fixtures only

Prerequisites: Node24, Java21 (JAVA_HOME), Maven, Docker Desktop Linux containers, Git and Chromium. The branch is local and unpublished; import the review bundle or use the provided review checkout. Preserve unrelated work; do not stash/reset/overwrite it. Do not run hosted migrations, set provider credentials, enable workers or deploy anything.

```powershell
git status --short
git branch --show-current
git rev-parse HEAD
git merge-base --is-ancestor 3eaca85c8eaed1deba39b6bba5f29ef73c4f0373 HEAD
if ($LASTEXITCODE -ne 0) { throw 'Unexpected base' }
git diff --check
node --version
java -version
mvn -version
docker info
if ($env:SUPABASE_TEST_DATABASE_URL) { throw 'Unset remote test database URL; only local disposable fixtures are authorized' }
function Invoke-Checked([scriptblock]$Command) { & $Command; if ($LASTEXITCODE -ne 0) { throw 'Validation command failed; inspect its log before continuing' } }
Invoke-Checked { npm ci }
Invoke-Checked { npm run typecheck }
Invoke-Checked { npm run lint }
Invoke-Checked { npm test }
Invoke-Checked { npm run test:components }
Push-Location .\backend
try {
    Remove-Item Env:CASTLY_TEST_SCHEMA_PATH -ErrorAction SilentlyContinue
    Invoke-Checked { mvn clean verify }
    $env:CASTLY_TEST_SCHEMA_PATH = 'reconciliation'
    Invoke-Checked { mvn clean verify }
} finally {
    Remove-Item Env:CASTLY_TEST_SCHEMA_PATH -ErrorAction SilentlyContinue
    Pop-Location
}
```

Run SQL suites after Maven, never while either is resetting its fixture or changing local cluster roles. Use a separate policy container:

```powershell
docker inspect castly-m734-policy-db *> $null
if ($LASTEXITCODE -ne 0) {
    docker run --name castly-m734-policy-db -e POSTGRES_PASSWORD=synthetic-local-only -d postgres:17-alpine
} else { docker start castly-m734-policy-db }
for ($attempt = 0; $attempt -lt 60; $attempt++) {
    docker exec castly-m734-policy-db pg_isready -h 127.0.0.1 -p 5432 -U postgres -d postgres
    if ($LASTEXITCODE -eq 0) { break }
    Start-Sleep -Milliseconds 500
}
if ($LASTEXITCODE -ne 0) { throw 'Disposable PostgreSQL not ready' }
$env:CASTLY_TEST_DB_CONTAINER = 'castly-m734-policy-db'
Invoke-Checked { npm run test:sql }
Remove-Item Env:CASTLY_TEST_DB_CONTAINER -ErrorAction SilentlyContinue
Invoke-Checked { npm run test:reconciliation }
```

## Import the unpublished review branch

Use a new empty checkout, leaving existing worktrees untouched. Download the review bundle alongside the ZIP. The bundle contains only the local branch delta and requires the merged M7.2 base from origin.

```powershell
$reviewBundle = (Resolve-Path .\castly-m73-m74-review.bundle).Path
git clone --no-checkout https://github.com/agarwalshubham1311-cmd/castly-mobile.git castly-m734-review
if ($LASTEXITCODE -ne 0) { throw 'Clone failed' }
Set-Location .\castly-m734-review
git bundle verify $reviewBundle
if ($LASTEXITCODE -ne 0) { throw 'Bundle prerequisite or verification failed' }
git fetch $reviewBundle refs/heads/feat/m7.3-m7.4-marketplace-operations-analytics:refs/heads/feat/m7.3-m7.4-marketplace-operations-analytics
if ($LASTEXITCODE -ne 0) { throw 'Bundle import failed; do not force update' }
git switch feat/m7.3-m7.4-marketplace-operations-analytics
git status --short
git rev-parse HEAD
```

Compare HEAD with release-metadata.json inside the ZIP before validation. Re-run the root dependency steps above from this new checkout. No branch is pushed by these commands.

## Admin build and real browser fixture

Run scripts from the admin package. The root mobile package has no admin `format`, `build`, `test:coverage` or `test:integration` script.

```powershell
Push-Location .\admin-dashboard
try {
    Invoke-Checked { npm ci }
    Invoke-Checked { npm run typecheck }
    Invoke-Checked { npm run lint }
    Invoke-Checked { npm run format }
    Invoke-Checked { npm run test:coverage }
    Invoke-Checked { npm run build }
    Invoke-Checked { npx playwright install chromium }
    $env:CASTLY_JAVA = Join-Path $env:JAVA_HOME 'bin\java.exe'
    $env:PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH = (& node -e "process.stdout.write(require('@playwright/test').chromium.executablePath())")
    $env:CASTLY_ADMIN_SCREENSHOT_DIR = Join-Path (Split-Path (Get-Location)) 'artifacts\phase7\m73-m74\screenshots'
    Invoke-Checked { npm run test:integration }
} finally { Pop-Location }
```

The runner prepares restricted disposable PostgreSQL, applies admin-test-fixtures.sql, m72-browser-fixtures.sql and m734-browser-fixtures.sql, launches a real Java jar and Next production BFF, and supplies local signed JWT/JWKS/Auth/TOTP/Storage fixtures. Synthetic subscription records never contact Google Play. Backend listens at 127.0.0.1:19180, fixture Auth at :19198, admin at :3017. The child process alone enables admin modules, disputes and safety reporting for synthetic review testing; providers/workers remain explicitly disabled. The runner shuts down its servers. Do not simultaneously run Maven, another browser runner or manual fixture resets on that DB. Real hosted MFA/Storage/provider/native behavior is not established by deterministic fixtures.

## Connected mobile export and browser fixture

Terminal 1, repository root:

```powershell
$env:EXPO_NO_DOTENV = '1'
$env:EXPO_NO_TELEMETRY = '1'
$env:EXPO_PUBLIC_BACKEND_MODE = 'supabase'
$env:EXPO_PUBLIC_BUSINESS_API_MODE = 'spring'
$env:EXPO_PUBLIC_SUPABASE_URL = 'http://127.0.0.1:8098'
$env:EXPO_PUBLIC_SUPABASE_ANON_KEY = 'sb_publishable_mobile_local_fixture'
$env:EXPO_PUBLIC_API_URL = 'http://127.0.0.1:8080'
$mobileExport = Join-Path $env:TEMP 'castly-m734-connected'
Invoke-Checked { npx expo export --platform web --output-dir $mobileExport }
$env:WEB_EXPORT_DIR = $mobileExport
$env:PORT = '8086'
node .\scripts\serve-web.cjs
```

Leave the static preview server running. Terminal 2, same repository root:

```powershell
$env:TEST_URL = 'http://127.0.0.1:8086'
$env:CASTLY_JAVA = Join-Path $env:JAVA_HOME 'bin\java.exe'
$env:CHROMIUM_PATH = (& node -e "process.stdout.write(require('playwright').chromium.executablePath())")
$env:CASTLY_SCREENSHOT_DIR = Join-Path (Get-Location) 'artifacts\phase7\m73-m74\mobile'
npm run test:mobile-api
if ($LASTEXITCODE -ne 0) { throw 'Deterministic mobile HTTP fixture failed' }
npm run test:backend
if ($LASTEXITCODE -ne 0) { throw 'Real Spring mobile regression failed' }
```

The first test intercepts HTTP in Chromium and does not start Spring. The second starts the real local Spring/JWKS/PostgreSQL fixture and resets its disposable DB. Use both sequentially after admin integration, never concurrently with Maven/admin fixtures. No Android/iOS device or native notification provider is used. Stop the preview server with Ctrl+C and remove temporary environment settings after testing.

## Performance and dependency review

```powershell
$env:CASTLY_BENCHMARK_TIERS = '10000,100000,1000000'
node .\scripts\benchmark-m734.cjs
if ($LASTEXITCODE -ne 0) { throw 'Local benchmark failed' }
Remove-Item Env:CASTLY_BENCHMARK_TIERS -ErrorAction SilentlyContinue
npm audit --json | Out-File -Encoding utf8 mobile-audit.json
npm --prefix .\admin-dashboard audit --json | Out-File -Encoding utf8 admin-audit.json
```

Benchmark creates only castly-m734-benchmark-db and castly_m734_benchmark_test, uses synthetic registered accounts, records warm SQL plans, and accepts no hosted URL. It is not mixed-workload/API capacity validation. npm audit is expected to fail on inherited mobile advisories; record them rather than silently accepting or applying breaking automatic fixes. Review ZIP contains sanitized summaries, screenshot gallery and reproducible code; it never authorizes production use.

## Browser regression timing correction

The connected mobile campaign test now waits for the parser’s committed review message and asserts both parsed dates before editing fields. Editing during parsing intentionally invalidates the pending draft. This removes a test synchronization race without modifying mobile behavior or relaxing the confirmed-availability expectation.
