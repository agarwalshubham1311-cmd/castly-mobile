# Final local Phase7 — Windows PowerShell validation (4 December 2026)

These commands validate a locally transferred review branch. They do not fetch/push, deploy, migrate hosted Supabase or enable production flags. Run from the worktree root. Use Java 21, Maven, Node 24 and Docker Desktop with Linux containers. Do not run fixture-resetting suites concurrently. All named databases below are disposable synthetic databases.

```powershell
$ErrorActionPreference = 'Stop'
git branch --show-current
git status --short
git rev-parse HEAD
java -version
mvn -version
node --version
docker version
New-Item -ItemType Directory -Force .\local-validation | Out-Null

npm ci
if ($LASTEXITCODE -ne 0) { throw 'Mobile npm ci failed' }
npm --prefix .\admin-dashboard ci
if ($LASTEXITCODE -ne 0) { throw 'Admin npm ci failed' }
npx --prefix .\admin-dashboard playwright install chromium
if ($LASTEXITCODE -ne 0) { throw 'Chromium installation failed' }

# Fresh schema; Java fixtures provision ONLY the local castly-spring-test-db.
Remove-Item Env:CASTLY_TEST_SCHEMA_PATH -ErrorAction SilentlyContinue
mvn -f .\backend\pom.xml clean verify *> .\local-validation\maven-fresh.log
if ($LASTEXITCODE -ne 0) { Get-Content .\local-validation\maven-fresh.log -Tail 80; throw 'Fresh backend failed' }
Select-String -Path .\local-validation\maven-fresh.log -Pattern 'Tests run:','BUILD SUCCESS'

$env:CASTLY_TEST_SCHEMA_PATH = 'reconciliation'
try {
  mvn -f .\backend\pom.xml clean verify *> .\local-validation\maven-reconciled.log
  if ($LASTEXITCODE -ne 0) { Get-Content .\local-validation\maven-reconciled.log -Tail 80; throw 'Reconciled backend failed' }
} finally { Remove-Item Env:CASTLY_TEST_SCHEMA_PATH -ErrorAction SilentlyContinue }
Select-String -Path .\local-validation\maven-reconciled.log -Pattern 'Tests run:','BUILD SUCCESS'

# Separate local security container, never SUPABASE_TEST_DATABASE_URL.
Remove-Item Env:SUPABASE_TEST_DATABASE_URL -ErrorAction SilentlyContinue
$env:CASTLY_TEST_DB_CONTAINER = 'castly-m734-policy-db'
docker inspect castly-m734-policy-db *> $null
if ($LASTEXITCODE -ne 0) {
  docker run --name castly-m734-policy-db -e POSTGRES_PASSWORD=castly-local-fixture-only -d postgres:16
  if ($LASTEXITCODE -ne 0) { throw 'Policy fixture container failed' }
} else {
  docker start castly-m734-policy-db | Out-Null
}
$ready = $false
for ($attempt = 0; $attempt -lt 60; $attempt++) {
  docker exec castly-m734-policy-db pg_isready -U postgres *> $null
  if ($LASTEXITCODE -eq 0) { $ready = $true; break }
  Start-Sleep -Seconds 1
}
if (-not $ready) { throw 'Disposable policy database not ready' }
npm run test:sql *> .\local-validation\sql-security.log
if ($LASTEXITCODE -ne 0) { Get-Content .\local-validation\sql-security.log -Tail 80; throw 'SQL security failed' }
npm run test:reconciliation *> .\local-validation\sql-reconciliation.log
if ($LASTEXITCODE -ne 0) { Get-Content .\local-validation\sql-reconciliation.log -Tail 80; throw 'SQL reconciliation failed' }

foreach ($script in @('typecheck','lint','format','test:coverage','build')) {
  npm --prefix .\admin-dashboard run $script *> ".\local-validation\admin-$($script.Replace(':','-')).log"
  if ($LASTEXITCODE -ne 0) { throw "Admin $script failed; inspect its log" }
}
# Real local Next BFF / Spring / JWT-JWKS / PostgreSQL. Runner resets synthetic fixtures.
# Uses installed Playwright browser by default; do not copy Linux executable paths to Windows.
Remove-Item Env:CASTLY_ADMIN_TEST_GROUP -ErrorAction SilentlyContinue
npm --prefix .\admin-dashboard run test:integration *> .\local-validation\admin-browser.log
if ($LASTEXITCODE -ne 0) { Get-Content .\local-validation\admin-browser.log -Tail 80; throw 'Admin browser failed' }

foreach ($script in @('typecheck','lint','test','test:components')) {
  npm run $script *> ".\local-validation\mobile-$($script.Replace(':','-')).log"
  if ($LASTEXITCODE -ne 0) { throw "Mobile $script failed; inspect its log" }
}
$env:EXPO_NO_TELEMETRY='1'
$env:EXPO_NO_DOTENV='1'
$env:EXPO_OFFLINE='1'
npm run export:web *> .\local-validation\expo-web.log
if ($LASTEXITCODE -ne 0) { throw 'Expo web export failed' }
# Audit may exit nonzero for reported advisories: retain output and review; do not force upgrades.
npm audit --json > .\local-validation\mobile-audit.json
npm --prefix .\admin-dashboard audit --json > .\local-validation\admin-audit.json
git diff --check
if ($LASTEXITCODE -ne 0) { throw 'Git whitespace check failed' }
git status --short
```

The local integration runner enables test-only flags in child processes and uses synthetic credentials/recipients; it does not alter deployment configuration. Notification providers, live billing, production workers and hosted services stay untouched. Java coverage is `backend/target/site/jacoco/index.html`; browser report is under admin-dashboard/playwright-report. Generated logs/build output are local artifacts, not application changes.

## Connected mobile fixture — separate export and preview

Terminal 1, repository root (after the Java/admin suites finish):

```powershell
$env:EXPO_NO_DOTENV='1'
$env:EXPO_NO_TELEMETRY='1'
$env:EXPO_OFFLINE='1'
$env:EXPO_PUBLIC_BACKEND_MODE='supabase'
$env:EXPO_PUBLIC_BUSINESS_API_MODE='spring'
$env:EXPO_PUBLIC_SUPABASE_URL='http://127.0.0.1:8098'
$env:EXPO_PUBLIC_SUPABASE_ANON_KEY='sb_publishable_mobile_local_fixture'
$env:EXPO_PUBLIC_API_URL='http://127.0.0.1:8080'
$mobileExport=Join-Path $env:TEMP 'castly-m734-connected'
npx expo export --platform web --output-dir $mobileExport
if ($LASTEXITCODE -ne 0) { throw 'Connected fixture export failed' }
$env:WEB_EXPORT_DIR=$mobileExport
$env:PORT='8086'
node .\scripts\serve-web.cjs
```

Leave that static server running. Terminal 2, same repository root:

```powershell
$env:TEST_URL='http://127.0.0.1:8086'
$env:CASTLY_JAVA=Join-Path $env:JAVA_HOME 'bin\java.exe'
$env:CHROMIUM_PATH=(& node -e "process.stdout.write(require('playwright').chromium.executablePath())")
$env:CASTLY_SCREENSHOT_DIR=Join-Path (Get-Location) 'artifacts\phase7\m73-m74\mobile'
npm run test:mobile-api *> .\local-validation\mobile-http-browser.log
if ($LASTEXITCODE -ne 0) { throw 'Deterministic mobile HTTP fixture failed' }
npm run test:backend *> .\local-validation\mobile-spring-browser.log
if ($LASTEXITCODE -ne 0) { throw 'Real Spring/JWT/PostgreSQL mobile workflows failed' }
```

The first runner intercepts HTTP; the second starts actual local Spring and resets disposable PostgreSQL. Both use the same connected Expo export, run sequentially, and do not contact hosted services. Stop the static preview with Ctrl+C. Remove temporary environment settings or close the fixture terminals afterward. Native-device and hosted production certification remain separate Phase 8 gates.



## Final revision additions — 4 December

The complete default admin runner now uses nine sequential fixture lifecycles: identity, users, operations, sources, reports, booking, executive, final-analytics and maintenance. Clear `CASTLY_ADMIN_TEST_GROUP` for the final full run. The last two exercise actual lifecycle/subscription responses, read-only maintenance statuses, permission/method denials, responsive layouts and Axe checks. Production flags remain false; local runner flags apply only to synthetic child processes.

Fresh/reconciled Java suites now include LifecycleApiTest, SubscriptionLifecycleApiTest, RetentionArchiveApiTest and RecoveryApiTest. SQL/reconciliation commands replay the exact four new migrations and their security suites. Do not individually run a new test against a schema whose migrations have not been replayed. SQL test transactions roll back; fixture-resetting Java/browser/mobile suites must remain sequential.

The archive migration revokes database TEMPORARY from PUBLIC: review this compatibility change before hosted adoption, and do not restore TEMP to restricted app/maintenance roles. No commands here authorize hosted adoption. Audit source retirement is blocked; local verification tests only safe archival and fixed nonpersonal aggregate retirement. Encryption tests use disposable keys, never production keys.

Optional isolated final-schema synthetic benchmark (after all resetting suites; never production):

```powershell
$env:CASTLY_BENCHMARK_TIERS='10000'
node .\backend\scripts\phase7-mixed-benchmark.cjs --all *> .\local-validation\mixed-benchmark.log
if ($LASTEXITCODE -ne 0) { Get-Content .\local-validation\mixed-benchmark.log -Tail 80; throw 'Local mixed benchmark failed' }
Remove-Item Env:CASTLY_BENCHMARK_TIERS -ErrorAction SilentlyContinue
```

The benchmark uses a separate named container/database. Review reported limits rather than assuming an existing container has CPU/memory ceilings. Windows requires a loopback-bound local benchmark PostgreSQL port; the harness preserves incompatible older containers and reports explicit safe rename instructions instead of deleting their data. Larger tiers are optional where local resources permit; no production capacity certification follows.

## Verify committed migration bytes

Windows checkout line-ending conversion may change worktree byte hashes without changing SQL semantics. Compare the reviewed SHA256 inventory with committed Git blob bytes using Node, rather than piping binary data through PowerShell text encoding:

```powershell
node -e "const fs=require('node:fs'),cp=require('node:child_process'),crypto=require('node:crypto');const m=JSON.parse(fs.readFileSync('docs/phase7/m73-m74/final-migration-hashes-2026-12-04.json','utf8'));for(const e of m.migrations){const b=cp.execFileSync('git',['show','HEAD:'+e.file]);if(crypto.createHash('sha256').update(b).digest('hex')!==e.sha256)throw Error('Migration hash mismatch: '+e.file);}console.log('PASS: '+m.migrations.length+' committed migration hashes');"
if ($LASTEXITCODE -ne 0) { throw 'Committed migration integrity failed' }
```

Do not alter historical migrations to match a hash or silently substitute an unrelated branch. These checks remain local and do not authorize hosted migration execution.

## Import the local review bundle without disturbing existing work

After downloading the bundle and external release-metadata.json into Downloads, this creates a separate local checkout. It refuses an existing destination and performs no GitHub push:

```powershell
$bundle=Join-Path $env:USERPROFILE 'Downloads\castly-phase7-local-review.bundle'
$metadata=Get-Content (Join-Path $env:USERPROFILE 'Downloads\release-metadata.json') -Raw | ConvertFrom-Json
$reviewPath=Join-Path $env:USERPROFILE 'castly\castly-phase7-final-review'
if (Test-Path $reviewPath) { throw 'Review destination already exists; choose a new empty destination, preserving existing work.' }
$bundleHash=(Get-FileHash $bundle -Algorithm SHA256).Hash.ToLowerInvariant()
if ($bundleHash -ne $metadata.artifacts.'castly-phase7-local-review.bundle'.sha256) { throw 'Bundle SHA256 mismatch' }
git clone --branch feat/m7.3-m7.4-marketplace-operations-analytics $bundle $reviewPath
if ($LASTEXITCODE -ne 0) { throw 'Local review clone failed' }
Set-Location $reviewPath
git bundle verify $bundle
if ($LASTEXITCODE -ne 0) { throw 'Bundle verification failed' }
$actualCommit=(git rev-parse HEAD).Trim()
if ($actualCommit -ne $metadata.commit) { throw 'Review commit does not match external metadata' }
git status --short
# origin intentionally points to the downloaded local bundle. Do not push or deploy.
# Continue with the prerequisite/npm/Maven/admin/mobile commands above.
```

The sanitized ZIP omits non-example environment files and raw logs. The Git bundle reproduces existing branch history, including pre-existing publishable client configuration; never treat that as permission to connect to hosted services. The supplied Expo commands explicitly disable dotenv and bind the connected export to loopback fixtures.

## Independent real Spring support fixture

After the normal `npm run test:backend` command finishes, run this second fixture from Terminal2 while Terminal1 still serves the connected export:

```powershell
node .\tests\spring-e2e.cjs --support-only *> .\local-validation\mobile-support-spring-browser.log
if ($LASTEXITCODE -ne 0) { Get-Content .\local-validation\mobile-support-spring-browser.log -Tail 80; throw 'Real Spring support workflow failed' }
```

The second process provisions a fresh disposable local database, enables only its local support/admin test gates, creates a case through signed-MFA Spring administrative HTTP, and verifies owner mobile replies/privacy requests, confidential-note separation and outsider denial. It does not reset counters inside the first workflow or weaken the Phase7 MFA gate on legacy subscription review. No hosted services, staff authority or privacy approval are granted to the case owner. Run the two processes sequentially.
