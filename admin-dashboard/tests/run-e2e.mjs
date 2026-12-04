// Local-only integration: real Next/Spring/JWT/JWKS/PostgreSQL; Auth/TOTP are deterministic fixtures.
import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import { fileURLToPath } from 'node:url';
import { spawn, spawnSync } from 'node:child_process';
const admin = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..'),
  root = path.resolve(admin, '..');
// Independent fixture lifecycles keep real authentication and private-operation quotas intact.
// Never reset live counters or increase production limits to fit a larger browser suite.
const groups = {
  identity: 'real MFA/JWT/session|guest and MFA-authenticated',
  users: 'M7[.]2',
  operations: 'M73 and M74',
  sources: 'purpose-scoped investigation',
  reports: 'dedicated report templates',
  booking: 'booking oversight cancellation',
  executive: 'effective executive inventory',
  'final-analytics': 'final lifecycle analytics preserve',
  maintenance: 'maintenance status remains',
};
const group = process.env.CASTLY_ADMIN_TEST_GROUP;
if (!group) {
  for (const name of Object.keys(groups)) {
    console.log(`Running independent admin integration fixture: ${name}`);
    const child = spawnSync(process.execPath, [fileURLToPath(import.meta.url)], {
      cwd: root,
      env: { ...process.env, CASTLY_ADMIN_TEST_GROUP: name },
      stdio: 'inherit',
    });
    if (child.status !== 0) process.exit(child.status ?? 1);
  }
  console.log(
    `PASS all ${Object.keys(groups).length} sequential admin integration fixture groups; production quotas unchanged.`,
  );
  process.exit(0);
}
if (!Object.hasOwn(groups, group)) throw new Error('Unknown admin integration fixture group');
const origin = 'http://127.0.0.1:3017',
  authOrigin = 'http://127.0.0.1:19198',
  apiOrigin = 'http://127.0.0.1:19180';
const uid = (n) => '00000000-0000-0000-0000-' + String(n).padStart(12, '0');
const { privateKey, publicKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'P-256' });
const jwk = {
  ...publicKey.export({ format: 'jwk' }),
  kid: 'admin-local',
  alg: 'ES256',
  use: 'sig',
};
function token(id, mfa = false) {
  const enc = (v) => Buffer.from(JSON.stringify(v)).toString('base64url'),
    now = Math.floor(Date.now() / 1000);
  const raw =
    enc({ alg: 'ES256', kid: jwk.kid, typ: 'JWT' }) +
    '.' +
    enc({
      iss: authOrigin + '/auth/v1',
      aud: 'authenticated',
      role: 'authenticated',
      sub: id,
      iat: now,
      exp: now + 3600,
      aal: mfa ? 'aal2' : 'aal1',
      session_id: '10000000-0000-0000-0000-' + id.slice(-12),
      amr: [{ method: mfa ? 'totp' : 'password', timestamp: now }],
    });
  return (
    raw +
    '.' +
    crypto
      .sign('sha256', Buffer.from(raw), { key: privateKey, dsaEncoding: 'ieee-p1363' })
      .toString('base64url')
  );
}
function claims(req) {
  try {
    const raw = (req.headers.authorization ?? '').slice(7),
      parts = raw.split('.');
    if (
      !crypto.verify(
        'sha256',
        Buffer.from(parts[0] + '.' + parts[1]),
        { key: publicKey, dsaEncoding: 'ieee-p1363' },
        Buffer.from(parts[2], 'base64url'),
      )
    )
      throw new Error();
    return JSON.parse(Buffer.from(parts[1], 'base64url').toString());
  } catch {
    return null;
  }
}
const factor = '20000000-0000-0000-0000-000000000001',
  challenge = '30000000-0000-0000-0000-000000000001';
const fixture = http.createServer(async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  const url = new URL(req.url, authOrigin);
  let raw = '';
  for await (const chunk of req) {
    raw += chunk;
    if (raw.length > 16384) {
      res.writeHead(413).end('{}');
      return;
    }
  }
  const body = raw ? JSON.parse(raw) : {};
  if (url.pathname.endsWith('jwks.json')) return res.end(JSON.stringify({ keys: [jwk] }));
  let id;
  if (url.pathname.endsWith('/token')) {
    if (body.password !== 'local-fixture-only') return res.writeHead(400).end('{}');
    id = [
      'source-review@example.test',
      'report-review@example.test',
      'booking-review@example.test',
      'executive-review@example.test',
      'final-analytics@example.test',
      'maintenance-review@example.test',
    ].includes(body.email)
      ? uid(39)
      : body.email === 'support-owner@example.test'
        ? uid(2)
        : body.email === 'super@example.test'
          ? uid(31)
          : body.email === 'operations@example.test'
            ? uid(36)
            : body.email === 'restricted@example.test'
              ? uid(87)
              : body.email === 'm72-moderator@example.test'
                ? uid(43)
                : body.email === 'moderator@example.test'
                  ? uid(32)
                  : body.email === 'support@example.test'
                    ? uid(33)
                    : body.email === 'analyst@example.test'
                      ? uid(34)
                      : body.email === 'invitee@example.test'
                        ? uid(40)
                        : uid(1);
    return res.end(
      JSON.stringify({ access_token: token(id), refresh_token: 'local-' + id, expires_in: 3600 }),
    );
  }
  if (req.method === 'GET' && url.pathname.startsWith('/storage/v1/object/sign/portfolio/')) {
    try {
      const raw = url.searchParams.get('token') ?? '',
        parts = raw.split('.');
      if (
        !crypto.verify(
          'sha256',
          Buffer.from(parts[0] + '.' + parts[1]),
          { key: publicKey, dsaEncoding: 'ieee-p1363' },
          Buffer.from(parts[2], 'base64url'),
        )
      )
        throw new Error();
      const payload = JSON.parse(Buffer.from(parts[1], 'base64url').toString());
      if (
        payload.exp <= Date.now() / 1000 ||
        payload.url !== url.pathname.slice('/storage/v1/object/sign/'.length)
      )
        throw new Error();
      res.setHeader('Content-Type', 'image/png');
      res.setHeader('Cache-Control', 'no-store');
      return res.end(
        Buffer.from(
          'iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAADklEQVR4XmMQMgljgAMABxoAncbTxfwAAAAASUVORK5CYII=',
          'base64',
        ),
      );
    } catch {
      return res.writeHead(403).end('{}');
    }
  }
  const jwt = claims(req);
  if (!jwt) return res.writeHead(401).end('{}');
  if (url.pathname.startsWith('/storage/v1/object/sign/portfolio/')) {
    if (jwt.sub !== uid(31) || body.expiresIn > 60 || body.expiresIn < 1)
      return res.writeHead(403).end('{}');
    const enc = (v) => Buffer.from(JSON.stringify(v)).toString('base64url');
    const raw =
      enc({ alg: 'ES256' }) +
      '.' +
      enc({
        exp: Math.floor(Date.now() / 1000) + body.expiresIn,
        url: url.pathname.slice('/storage/v1/object/sign/'.length),
      });
    const signature = crypto
      .sign('sha256', Buffer.from(raw), { key: privateKey, dsaEncoding: 'ieee-p1363' })
      .toString('base64url');
    return res.end(
      JSON.stringify({
        signedURL: url.pathname.slice('/storage/v1'.length) + '?token=' + raw + '.' + signature,
      }),
    );
  }
  if (url.pathname.endsWith('/user'))
    return res.end(
      JSON.stringify({
        id: jwt.sub,
        factors: [{ id: factor, factor_type: 'totp', status: 'verified' }],
      }),
    );
  if (url.pathname.endsWith('/challenge')) return res.end(JSON.stringify({ id: challenge }));
  if (url.pathname.endsWith('/verify')) {
    if (body.code !== '123456' || body.challenge_id !== challenge)
      return res.writeHead(400).end('{}');
    return res.end(
      JSON.stringify({ access_token: token(jwt.sub, true), refresh_token: 'local-' + jwt.sub }),
    );
  }
  if (url.pathname.endsWith('/logout')) return res.writeHead(204).end();
  res.writeHead(404).end('{}');
});
function run(cmd, args, options = {}) {
  const r = spawnSync(cmd, args, { cwd: root, encoding: 'utf8', ...options });
  if (r.status !== 0) throw new Error(r.stderr || r.stdout || 'Command failed');
  return r.stdout;
}
async function ready(url) {
  for (let n = 0; n < 160; n++) {
    try {
      if ((await fetch(url)).ok) return;
    } catch {}
    await new Promise((r) => setTimeout(r, 250));
  }
  throw new Error('Local test server did not become ready: ' + url);
}
let java, next;
const logs = [];
try {
  run(process.execPath, ['backend/scripts/prepare-test-db.cjs']);
  run(
    'docker',
    [
      'exec',
      '-i',
      'castly-spring-test-db',
      'psql',
      '-U',
      'postgres',
      '-d',
      'castly_spring_test',
      '-v',
      'ON_ERROR_STOP=1',
    ],
    { input: fs.readFileSync(path.join(root, 'backend/scripts/admin-test-fixtures.sql'), 'utf8') },
  );
  run(
    'docker',
    [
      'exec',
      '-i',
      'castly-spring-test-db',
      'psql',
      '-U',
      'postgres',
      '-d',
      'castly_spring_test',
      '-v',
      'ON_ERROR_STOP=1',
    ],
    { input: fs.readFileSync(path.join(root, 'backend/scripts/m72-browser-fixtures.sql'), 'utf8') },
  );
  run(
    'docker',
    [
      'exec',
      '-i',
      'castly-spring-test-db',
      'psql',
      '-U',
      'postgres',
      '-d',
      'castly_spring_test',
      '-v',
      'ON_ERROR_STOP=1',
    ],
    {
      input: fs.readFileSync(path.join(root, 'backend/scripts/m734-browser-fixtures.sql'), 'utf8'),
    },
  );
  if (group === 'executive')
    run(
      'docker',
      [
        'exec',
        '-i',
        'castly-spring-test-db',
        'psql',
        '-U',
        'postgres',
        '-d',
        'castly_spring_test',
        '-v',
        'ON_ERROR_STOP=1',
      ],
      {
        input: fs.readFileSync(
          path.join(root, 'backend/scripts/executive-browser-fixtures.sql'),
          'utf8',
        ),
      },
    );
  await new Promise((r) => fixture.listen(19198, '127.0.0.1', r));
  const javaLog = fs.openSync(path.join(os.tmpdir(), 'castly-admin-e2e-java.log'), 'w');
  logs.push(javaLog);
  run(
    'docker',
    [
      'exec',
      '-i',
      'castly-spring-test-db',
      'psql',
      '-U',
      'postgres',
      '-d',
      'castly_spring_test',
      '-v',
      'ON_ERROR_STOP=1',
    ],
    {
      input: fs.readFileSync(
        path.join(root, 'backend/scripts/billing-browser-fixtures.sql'),
        'utf8',
      ),
    },
  );
  run(
    'docker',
    [
      'exec',
      '-i',
      'castly-spring-test-db',
      'psql',
      '-U',
      'postgres',
      '-d',
      'castly_spring_test',
      '-v',
      'ON_ERROR_STOP=1',
    ],
    {
      input: fs.readFileSync(
        path.join(root, 'backend/scripts/investigation-browser-fixtures.sql'),
        'utf8',
      ),
    },
  );
  java = spawn(
    process.env.CASTLY_JAVA ?? 'java',
    ['-jar', path.join(root, 'backend/target/castly-api-0.1.0-SNAPSHOT.jar')],
    {
      cwd: root,
      env: {
        ...process.env,
        PORT: '19180',
        DATABASE_URL: 'jdbc:postgresql://127.0.0.1:55432/castly_spring_test',
        DATABASE_USERNAME: 'castly_api',
        DATABASE_PASSWORD: 'castly-api-local-test',
        SUPABASE_JWT_ISSUER: authOrigin + '/auth/v1',
        JWT_SIGNING_MODE: 'jwks',
        CASTLY_ADMIN_ENABLED: 'true',
        CASTLY_ADMIN_USERS_ENABLED: 'true',
        CASTLY_ADMIN_OPERATIONS_ENABLED: 'true',
        CASTLY_ADMIN_INVESTIGATION_SOURCES_ENABLED: 'true',
        CASTLY_ADMIN_EXECUTIVE_INVENTORY_ENABLED: 'true',
        CASTLY_ADMIN_LIFECYCLE_ANALYTICS_ENABLED: 'true',
        CASTLY_ADMIN_SUBSCRIPTION_ANALYTICS_ENABLED: 'true',
        CASTLY_ARCHIVE_WORKER_ENABLED: 'false',
        CASTLY_ARCHIVE_POLICY_APPROVED: 'false',
        CASTLY_ADMIN_REPORT_TEMPLATES_ENABLED: 'true',
        CASTLY_SUPPORT_ENABLED: 'true',
        CASTLY_BILLING_OPERATIONS_ENABLED: 'true',
        CASTLY_RETENTION_WORKER_ENABLED: 'false',
        CASTLY_RETENTION_POLICY_APPROVED: 'false',
        CASTLY_ADMIN_ANALYTICS_ENABLED: 'true',
        CASTLY_ADMIN_EXPORTS_ENABLED: 'true',
        CASTLY_ADMIN_ENFORCEMENT_ENABLED: 'true',
        CASTLY_VERIFICATION_ENABLED: 'true',
        CASTLY_DISPUTES_ENABLED: 'true',
        CASTLY_SAFETY_REPORTING_ENABLED: 'true',
        SUPABASE_PUBLISHABLE_KEY: 'sb_publishable_local_fixture',
        CASTLY_ADMIN_AUDIT_KEY: 'local-fixture-audit-key-32-characters-long',
        CASTLY_SUBSCRIPTIONS_ENABLED: 'false',
        CASTLY_GOOGLE_PLAY_ENABLED: 'false',
        CASTLY_NOTIFICATIONS_ENABLED: 'false',
        CASTLY_PHASE6_WORKER_ENABLED: 'false',
        CASTLY_PHASE6_WORKER_JDBC_URL: '',
        CASTLY_PHASE6_WORKER_DB_USER: '',
        CASTLY_PHASE6_WORKER_DB_PASSWORD: '',
        CASTLY_PHASE6_PUSH_PROVIDER: 'disabled',
        CASTLY_PHASE6_EMAIL_PROVIDER: 'disabled',
      },
      stdio: ['ignore', javaLog, javaLog],
    },
  );
  await ready(apiOrigin + '/actuator/health');
  const nextLog = fs.openSync(path.join(os.tmpdir(), 'castly-admin-e2e-next.log'), 'w');
  logs.push(nextLog);
  next = spawn(
    process.execPath,
    [
      path.join(admin, 'node_modules/next/dist/bin/next'),
      'start',
      '--hostname',
      '127.0.0.1',
      '--port',
      '3017',
    ],
    {
      cwd: admin,
      env: {
        ...process.env,
        NEXT_TELEMETRY_DISABLED: '1',
        CASTLY_ADMIN_UI_ENABLED: 'true',
        CASTLY_ADMIN_LOCAL_TEST: 'true',
        ADMIN_ORIGIN: origin,
        CASTLY_API_URL: apiOrigin,
        SUPABASE_URL: authOrigin,
        SUPABASE_PUBLISHABLE_KEY: 'sb_publishable_local_fixture',
      },
      stdio: ['ignore', nextLog, nextLog],
    },
  );
  await ready(origin + '/login');
  const test = spawn(
    process.execPath,
    [path.join(admin, 'node_modules/@playwright/test/cli.js'), 'test', '--grep', groups[group]],
    {
      cwd: admin,
      env: {
        ...process.env,
        CASTLY_ADMIN_TEST_URL: origin,
        CASTLY_ADMIN_TEST_OUTPUT:
          process.env.CASTLY_ADMIN_TEST_OUTPUT ??
          path.join(os.tmpdir(), 'castly-admin-e2e-results', group),
        PLAYWRIGHT_HTML_OUTPUT_DIR: path.join(os.tmpdir(), 'castly-admin-e2e-reports', group),
      },
      stdio: 'inherit',
    },
  );
  process.exitCode = await new Promise((r) => test.on('exit', r));
  if (process.exitCode === 0) {
    const audit = run('docker', [
      'exec',
      'castly-spring-test-db',
      'psql',
      '-X',
      '-At',
      '-U',
      'postgres',
      '-d',
      'castly_spring_test',
      '-c',
      "select count(*) from public.trust_audit_logs where action='portfolio.preview_issued' and resource_id='72800000-0000-0000-0000-000000000002'",
    ]);
    if (audit.trim() !== (group === 'users' ? '1' : '0'))
      throw new Error('Portfolio preview audit must match its owning scenario group exactly');
  }
} finally {
  for (const child of [next, java])
    if (child) {
      child.kill('SIGTERM');
      await new Promise((r) => child.once('exit', r));
    }
  fixture.close();
  for (const log of logs) fs.closeSync(log);
}
