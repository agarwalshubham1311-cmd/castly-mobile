import AxeBuilder from '@axe-core/playwright';
import { test, expect, type Page } from '@playwright/test';
import fs from 'node:fs';
import path from 'node:path';
const u = (n: number) => '00000000-0000-0000-0000-' + String(n).padStart(12, '0');
async function signin(page: Page, email: string) {
  await page.goto('/login');
  await page.getByLabel('Email address').fill(email);
  await page.getByLabel('Password', { exact: true }).fill('local-fixture-only');
  await page.getByRole('button', { name: 'Continue securely' }).click();
  await expect(page.getByRole('heading', { name: 'Verify your access' })).toBeVisible();
  await page.getByLabel('Authenticator code').fill('123456');
  await page.getByRole('button', { name: 'Verify MFA' }).click();
}
test('real MFA/JWT/session, invitation activation, audited change and recipient isolation', async ({
  page,
  browser,
}) => {
  await signin(page, 'super@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  expect(
    (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
  ).toEqual([]);
  const cookies = await page.context().cookies();
  expect(
    cookies
      .filter((c) => c.name.startsWith('castly_admin_'))
      .every((c) => c.httpOnly && c.sameSite === 'Strict'),
  ).toBeTruthy();
  expect(await page.evaluate(() => localStorage.length)).toBe(0);
  await page.getByRole('link', { name: 'Administrators', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Administrator directory' })).toBeVisible();
  await page.getByLabel('Approved account UUID').fill(u(40));
  await page.getByLabel('Initial role').selectOption('ANALYST');
  await page.getByLabel('Approval reason').fill('Local browser analyst approval');
  await page.getByRole('button', { name: 'Create invitation' }).click();
  const token = (await page.getByTestId('invitation-secret').textContent())!.trim();
  expect(token).toHaveLength(43);
  await page.getByRole('link', { name: 'Audit logs' }).click();
  await expect(page.getByText('invitation.created', { exact: true })).toBeVisible();
  expect(await page.content()).not.toContain(token);
  const guest = await browser.newContext(),
    invitee = await guest.newPage();
  await signin(invitee, 'invitee@example.test');
  await expect(
    invitee.getByText(
      'MFA verified. If invited, activate your invitation below; otherwise contact operations.',
    ),
  ).toBeVisible();
  await invitee.getByRole('link', { name: /Activate an approved invitation/ }).click();
  await invitee.getByLabel('Invitation secret').fill(token);
  await invitee.getByLabel('Acceptance reason').fill('Approved invitation accepted');
  await invitee.getByRole('button', { name: 'Activate access' }).click();
  await expect(invitee.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await expect(invitee.getByRole('link', { name: 'Administrators', exact: true })).toHaveCount(0);
  const denied = await invitee.request.get('/api/backend/audit');
  expect(denied.status()).toBe(403);
  const csrf = await invitee.request.post('/api/backend/invitations', {
    headers: { Origin: 'https://evil.test' },
    data: {},
  });
  expect(csrf.status()).toBe(403);
  await invitee.getByRole('button', { name: 'Sign out' }).click();
  await expect(invitee.getByRole('heading', { name: 'Welcome back' })).toBeVisible();
  expect((await guest.cookies()).filter((c) => c.name.startsWith('castly_admin_'))).toHaveLength(0);
  await guest.close();
  const dir = path.resolve(process.env.CASTLY_ADMIN_SCREENSHOT_DIR ?? '../artifacts/phase7');
  fs.mkdirSync(dir, { recursive: true });
  await page.goto('/dashboard');
  await expect(page.getByRole('table').getByRole('row').nth(1)).toBeVisible();
  for (const width of [360, 390, 430, 1440]) {
    await page.setViewportSize({ width, height: 932 });
    await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    ).toBeTruthy();
    await page.screenshot({ path: path.join(dir, `overview-${width}.png`), fullPage: true });
  }
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.goto('/settings/admins');
  await expect(page.getByRole('heading', { name: 'Administrator directory' })).toBeVisible();
  await expect(page.getByRole('row').filter({ hasText: u(31) })).toBeVisible();
  await page.screenshot({ path: path.join(dir, 'administrators-1440.png'), fullPage: true });
  expect(
    (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
  ).toEqual([]);
  const row = page.getByRole('row').filter({ hasText: u(32) });
  await row.getByRole('button', { name: 'Manage access' }).click();
  await page.getByRole('checkbox', { name: 'MODERATOR', exact: true }).uncheck();
  await page.getByRole('checkbox', { name: 'ANALYST', exact: true }).check();
  await page.getByLabel('Reason for change').fill('Local browser role update');
  await page.getByRole('button', { name: 'Confirm access change' }).click();
  await expect(page.getByRole('dialog')).toHaveCount(0);
  await expect(row).toContainText('ANALYST');
  await page.goto('/audit');
  await expect(page.getByText('principal.changed', { exact: true })).toBeVisible();
  await page.screenshot({ path: path.join(dir, 'audit-1440.png'), fullPage: true });
  const bad = await page.request.get('/api/backend/account');
  expect(bad.status()).toBe(404);
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('heading', { name: 'Welcome back' })).toBeVisible();
});

test('guest and MFA-authenticated non-admin remain outside protected dashboard and APIs', async ({
  page,
}) => {
  await page.goto('/dashboard');
  await expect(page.getByRole('heading', { name: 'Welcome back' })).toBeVisible();
  expect((await page.request.get('/api/backend/audit')).status()).toBe(401);
  const noOrigin = await page.request.post('/api/auth/login', {
    data: { email: 'regular@example.test', password: 'local-fixture-only' },
  });
  expect(noOrigin.status()).toBe(403);
  await signin(page, 'regular@example.test');
  await expect(
    page.getByText(
      'MFA verified. If invited, activate your invitation below; otherwise contact operations.',
    ),
  ).toBeVisible();
  // Without a session cookie, Spring first rejects the missing required header.
  expect((await page.request.get('/api/backend/me')).status()).toBe(400);
  const sessionCookie = (await page.context().cookies()).find(
    (c) => c.name === 'castly_admin_session',
  );
  expect(sessionCookie).toBeUndefined();
  await page.goto('/settings/admins');
  await expect(page.getByRole('heading', { name: 'Welcome back' })).toBeVisible();
  // A syntactically valid forged cookie must reach and fail actual server authorization.
  await page.context().addCookies([
    {
      name: 'castly_admin_session',
      value: u(99),
      url: 'http://127.0.0.1:3017',
      httpOnly: true,
      sameSite: 'Strict',
    },
  ]);
  expect((await page.request.get('/api/backend/me')).status()).toBe(403);
  expect((await page.request.get('/api/backend/principals')).status()).toBe(403);
  expect((await page.request.get('/api/backend/audit')).status()).toBe(403);
  expect((await page.request.get('/api/backend/account')).status()).toBe(404);
  await page.goto('/settings/admins');
  await expect(page.getByRole('heading', { name: 'Restricted operations' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Administrator directory' })).toHaveCount(0);
});

test('M7.2 directory filters, support privacy, details, responsive pages and analyst denial', async ({
  page,
  browser,
}) => {
  await signin(page, 'support@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await page.route('**/api/backend/users?*', (route) => route.abort('failed'));
  await page.getByRole('link', { name: 'Users', exact: true }).click();
  await expect(page.getByRole('main').getByRole('alert')).toBeVisible();
  await page.unroute('**/api/backend/users?*');
  await page.getByRole('button', { name: 'Retry', exact: true }).click();
  await expect(page.getByRole('link', { name: 'Test user 1', exact: true })).toBeVisible();
  const dir = path.resolve(process.env.CASTLY_ADMIN_SCREENSHOT_DIR ?? '../artifacts/phase7');
  fs.mkdirSync(dir, { recursive: true });
  for (const width of [360, 390, 430, 1440]) {
    await page.setViewportSize({ width, height: 932 });
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    ).toBeTruthy();
    await page.screenshot({ path: path.join(dir, `m72-users-${width}.png`), fullPage: true });
  }
  expect(
    (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
  ).toEqual([]);
  await page.getByLabel('Name prefix').fill('Test user 8');
  await page.getByLabel('Account type', { exact: true }).selectOption('talent');
  await page.getByLabel('Verification state').selectOption('PENDING');
  await page.getByRole('button', { name: 'Apply filters' }).click();
  await page.getByRole('link', { name: 'Test user 88', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Talent profile', exact: true })).toBeVisible();
  await expect(page.getByText('Lavender fixture talent', { exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Relevant bookings' })).toBeVisible();
  const detail = await page.request.get('/api/backend/users/' + u(88));
  const body = await detail.json();
  expect(detail.status()).toBe(200);
  expect(body.account.verification_status).toBe('PENDING');
  expect(body).not.toHaveProperty('evidence');
  expect((await page.request.get('/api/backend/users/verifications')).status()).toBe(403);
  await page.screenshot({ path: path.join(dir, 'm72-user-detail-1440.png'), fullPage: true });
  const other = await browser.newContext(),
    analyst = await other.newPage();
  await signin(analyst, 'analyst@example.test');
  await expect(analyst.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await expect(analyst.getByRole('link', { name: 'Users', exact: true })).toHaveCount(0);
  expect((await analyst.request.get('/api/backend/users')).status()).toBe(403);
  await other.close();
});

test('M7.2 reviewer decisions retain evidence privacy, reasons and stale-version protection', async ({
  page,
}) => {
  await signin(page, 'super@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await page.getByRole('link', { name: 'Verifications', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Verification review' })).toBeVisible();
  await page.getByRole('button', { name: 'Review evidence' }).click();
  await expect(
    page.getByText('00000000-0000-0000-0000-000000000088/review.jpg', { exact: false }),
  ).toBeVisible();
  const dir = path.resolve(process.env.CASTLY_ADMIN_SCREENSHOT_DIR ?? '../artifacts/phase7');
  const applicationUrl = '/api/backend/users/verifications/72800000-0000-0000-0000-000000000002';
  const initialEvidence = (await (await page.request.get(applicationUrl)).json()).evidence[0]
    .id as string;
  await page.getByRole('button', { name: 'Prepare image preview' }).click();
  const preview = page.getByRole('link', { name: /Open portfolio image in new tab/ });
  await expect(preview).toBeVisible();
  expect(await preview.getAttribute('href')).toMatch(
    /^http:\/\/127\.0\.0\.1:19198\/storage\/v1\/object\/sign\/portfolio\//,
  );
  const popupPromise = page.waitForEvent('popup');
  await preview.click();
  const imagePage = await popupPromise;
  await expect(imagePage.locator('img')).toBeVisible();
  expect(
    await imagePage
      .locator('img')
      .evaluate(
        (img: HTMLImageElement) =>
          img.complete && img.naturalWidth === 2 && img.naturalHeight === 2,
      ),
  ).toBeTruthy();
  await imagePage.close();
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.screenshot({ path: path.join(dir, 'm72-verifications-1440.png'), fullPage: true });
  expect(
    (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
  ).toEqual([]);
  await page.getByRole('button', { name: 'Reject verification', exact: true }).click();
  await page.getByLabel('Decision reason').fill('Local synthetic portfolio review rejection');
  await page.getByRole('button', { name: 'Confirm decision', exact: true }).click();
  await expect(page.getByRole('dialog')).toHaveCount(0);
  await expect(page.getByText('No pending applications.')).toBeVisible();
  await expect(
    page.getByText('Local synthetic portfolio review rejection', { exact: false }),
  ).toBeVisible();
  await expect(
    page.getByText('No evidence is available under the current privacy and review rules.'),
  ).toBeVisible();
  const stale = await page.request.post(
    '/api/backend/users/verifications/72800000-0000-0000-0000-000000000002/decision',
    {
      headers: { Origin: 'http://127.0.0.1:3017' },
      data: {
        expected_revision: 1,
        expected_status: 'PENDING',
        decision: 'VERIFIED',
        reason: 'Stale browser decision must fail',
      },
    },
  );
  expect(stale.status()).toBe(409);
  const finalDetail = await page.request.get(
    '/api/backend/users/verifications/72800000-0000-0000-0000-000000000002',
  );
  expect((await finalDetail.json()).evidence).toEqual([]);
  const finalizedPreview = await page.request.post(
    applicationUrl + '/evidence/' + initialEvidence + '/preview',
    { headers: { Origin: 'http://127.0.0.1:3017' }, data: {} },
  );
  expect(finalizedPreview.status()).toBe(404);
});

test('M7.2 restricted-role suspension and independent appeal preserve account privacy', async ({
  page,
  browser,
}) => {
  await signin(page, 'm72-moderator@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await page.goto('/users/' + u(87));
  await expect(
    page.getByRole('heading', { name: 'Account access · ACTIVE', exact: true }),
  ).toBeVisible();
  await page
    .getByRole('combobox', { name: 'Enforcement state', exact: true })
    .selectOption('TEMPORARILY_SUSPENDED');
  await page.getByRole('combobox', { name: 'Duration', exact: true }).selectOption('24');
  await page
    .getByRole('textbox', { name: 'User-visible explanation', exact: true })
    .fill('Protective account hold while account security is reviewed.');
  await page
    .getByRole('textbox', { name: 'Evidence reference', exact: true })
    .fill('local:reviewed-support-case');
  await page
    .getByRole('textbox', { name: 'Confidential investigation notes', exact: true })
    .fill('Confidential browser fixture notes: never disclose to the account.');
  await page.getByRole('button', { name: 'Review enforcement decision', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirm reviewed action' }).click();
  await expect(
    page.getByRole('heading', { name: 'Account access · TEMPORARILY SUSPENDED', exact: true }),
  ).toBeVisible();
  const dir = path.resolve(process.env.CASTLY_ADMIN_SCREENSHOT_DIR ?? '../artifacts/phase7');
  fs.mkdirSync(dir, { recursive: true });
  for (const [width, height] of [
    [1440, 1000],
    [360, 800],
    [390, 844],
    [430, 932],
  ]) {
    await page.setViewportSize({ width, height });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(
      true,
    );
    await page.screenshot({
      path: path.join(dir, 'm72-restrictions-' + width + '.png'),
      fullPage: true,
    });
  }
  const login = await page.request.post('http://127.0.0.1:19198/auth/v1/token', {
    data: { email: 'restricted@example.test', password: 'local-fixture-only' },
  });
  const token = (await login.json()).access_token,
    headers = { Authorization: 'Bearer ' + token };
  const access = await page.request.get('http://127.0.0.1:19180/api/v1/account/access', {
    headers,
  });
  expect(access.status()).toBe(200);
  const current = await access.json();
  expect(current.state).toBe('TEMPORARILY_SUSPENDED');
  expect(JSON.stringify(current)).not.toContain('Confidential browser fixture notes');
  const appeal = await page.request.post('http://127.0.0.1:19180/api/v1/account/appeals', {
    headers,
    data: {
      request_key: crypto.randomUUID(),
      operation: 'APPEAL_SUBMIT',
      payload: {
        decision_id: current.decisions[0].id,
        statement: 'Please independently review the account security evidence.',
        evidence_ref: 'local:appeal-evidence',
      },
    },
  });
  expect(appeal.status()).toBe(200);
  const appealId = (await appeal.json()).resource_id;
  const ownReview = await page.request.post('/api/backend/users/' + u(87) + '/access', {
    headers: { Origin: 'http://127.0.0.1:3017' },
    data: {
      request_key: crypto.randomUUID(),
      operation: 'APPEAL_REVIEW',
      payload: { appeal_id: appealId, appeal_version: 1 },
    },
  });
  expect(ownReview.status()).toBe(403);
  const context = await browser.newContext(),
    ops = await context.newPage();
  await ops.setViewportSize({ width: 1440, height: 1000 });
  await signin(ops, 'operations@example.test');
  await expect(ops.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await ops.goto('/account-queues');
  await expect(
    ops.getByRole('link', { name: 'Review account ' + u(87), exact: true }),
  ).toBeVisible();
  await ops.screenshot({ path: path.join(dir, 'm72-appeal-queue-1440.png'), fullPage: true });
  await ops.goto('/users/' + u(87));
  await ops.getByRole('button', { name: 'Begin independent review' }).click();
  await ops.getByRole('dialog').getByRole('button', { name: 'Confirm reviewed action' }).click();
  await expect(ops.getByText('UNDER_REVIEW · Due', { exact: false })).toBeVisible();
  await ops
    .getByRole('combobox', { name: 'Enforcement state', exact: true })
    .selectOption('ACTIVE');
  await ops
    .getByRole('textbox', { name: 'Evidence reference', exact: true })
    .fill('local:independent-review');
  await ops
    .getByRole('textbox', { name: 'User-visible explanation', exact: true })
    .fill('Independent review supports restoring account access.');
  await ops
    .getByRole('textbox', { name: 'Public appeal resolution', exact: true })
    .fill('Independent review supports restoring account access.');
  await ops.getByRole('button', { name: 'Review overturned', exact: true }).click();
  await ops.getByRole('dialog').getByRole('button', { name: 'Confirm reviewed action' }).click();
  await expect(
    ops.getByRole('heading', { name: 'Account access · ACTIVE', exact: true }),
  ).toBeVisible();
  await expect(ops.getByText('OVERTURNED · Due', { exact: false })).toBeVisible();
  await ops.screenshot({ path: path.join(dir, 'm72-appeal-overturned-1440.png'), fullPage: true });
  expect(
    (await new AxeBuilder({ page: ops }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
  ).toEqual([]);
  await context.close();
});

test('M73 and M74 real BFF operations, confidential cases, suppressed analytics and exports', async ({
  page,
  browser,
}) => {
  test.setTimeout(180000);
  // Next owns an empty route-announcement alert; check every nonempty error message.
  await signin(page, 'super@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await page.goto('/operations');
  await expect(
    page.getByRole('heading', { name: 'Marketplace operations', exact: true }),
  ).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Upcoming accepted bookings' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Unassigned active support' })).toBeVisible();
  const dir =
    process.env.CASTLY_ADMIN_SCREENSHOT_DIR ??
    path.join(process.cwd(), '../artifacts/phase7/m73-m74/screenshots');
  fs.mkdirSync(dir, { recursive: true });
  for (const route of [
    'operations',
    'operations/booking',
    'operations/billing',
    'operations/billing/issues',
    'operations/billing/memberships',
    'operations/billing/75300000-0000-0000-0000-000000000001',
    'operations/dispute',
    'operations/report',
    'operations/subscription',
    'operations/grant',
    'investigations',
    'support',
    'analytics/marketplace',
    'analytics/finance',
    'analytics/executive',
    'analytics/growth',
    'analytics/engagement',
    'analytics/trust',
    'analytics/operations',
    'reports',
  ]) {
    await page.goto('/' + route);
    await expect(page.getByRole('status')).toHaveCount(0);
    await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
    if (route === 'analytics/executive' || route === 'analytics/growth')
      await expect(page.getByRole('heading', { name: 'Current lifetime inventory' })).toBeVisible();
    if (route === 'operations/billing/75300000-0000-0000-0000-000000000001') {
      await page
        .getByRole('textbox', { name: 'Initial finance finding' })
        .fill('Synthetic finance-only browser reconciliation finding');
      await page.getByRole('button', { name: 'Review new reconciliation case' }).click();
      const created = page.waitForResponse(
        (r) =>
          r.request().method() === 'POST' &&
          r.url().endsWith('/75300000-0000-0000-0000-000000000001/cases'),
      );
      await page.getByRole('dialog').getByRole('button', { name: 'Confirm case creation' }).click();
      expect((await created).status()).toBe(200);
      await expect(page.getByRole('dialog')).toHaveCount(0);
      await expect(page.getByRole('combobox', { name: 'Coordination status' })).toBeVisible();
      await page.getByRole('combobox', { name: 'Coordination status' }).selectOption('ASSIGNED');
      await page
        .getByRole('combobox', { name: 'Assigned finance reviewer' })
        .selectOption('00000000-0000-0000-0000-000000000031');
      await page
        .getByRole('textbox', { name: 'Coordination finding' })
        .fill('Synthetic browser assignment preserves provider and entitlement boundaries');
      await page.getByRole('button', { name: 'Review coordination change' }).click();
      const changed = page.waitForResponse(
        (r) => r.request().method() === 'PATCH' && r.url().includes('/operations/billing/cases/'),
      );
      await page
        .getByRole('dialog')
        .getByRole('button', { name: 'Confirm coordination change' })
        .click();
      expect((await changed).status()).toBe(200);
      await expect(page.getByRole('dialog')).toHaveCount(0);
      await expect(page.getByRole('heading', { name: 'ASSIGNED · NORMAL' })).toBeVisible();
    }
    if (route === 'operations/billing/issues') {
      await expect(page.getByRole('heading', { name: 'Unresolved billing issues' })).toBeVisible();
      await expect(
        page.getByRole('link', { name: '75300000-0000-0000-0000-000000000001' }),
      ).toBeVisible();
      await page.getByRole('combobox', { name: 'Minimum unresolved age' }).selectOption('24');
      await expect(
        page.getByText('No matching issues in this bounded page.', { exact: false }),
      ).toBeVisible();
      await page.getByRole('combobox', { name: 'Minimum unresolved age' }).selectOption('0');
      await expect(
        page.getByRole('link', { name: '75300000-0000-0000-0000-000000000001' }),
      ).toBeVisible();
    }
    if (route === 'operations/billing/memberships') {
      await expect(page.getByRole('heading', { name: 'Membership provenance' })).toBeVisible();
      await expect(
        page.getByText('PAID_VERIFIED: no verified charge/settlement relationship installed', {
          exact: true,
        }),
      ).toBeVisible();
      await page.getByRole('combobox', { name: 'Classification' }).selectOption('PAID_VERIFIED');
      await expect(
        page.getByText('No matching source-backed grants.', { exact: false }),
      ).toBeVisible();
      await page.getByRole('combobox', { name: 'Classification' }).selectOption('UNKNOWN');
      await expect(
        page.getByRole('cell', { name: 'NO_VERIFIED_CLASSIFICATION', exact: true }).first(),
      ).toBeVisible();
    }
    if (route === 'operations/billing') {
      await expect(page.getByRole('heading', { name: 'Recorded state totals' })).toBeVisible();
      await expect(
        page.getByRole('link', { name: '75300000-0000-0000-0000-000000000001' }),
      ).toBeVisible();
      await page.getByRole('combobox', { name: 'Minimum operation age' }).selectOption('24');
      await expect(page.getByText('No matching recorded processing operations.')).toBeVisible();
      await page.getByRole('combobox', { name: 'Minimum operation age' }).selectOption('0');
      await expect(
        page.getByRole('link', { name: '75300000-0000-0000-0000-000000000001' }),
      ).toBeVisible();
    }
    if (route === 'analytics/engagement') {
      await expect(
        page.getByRole('heading', { name: 'Distinct engagement windows' }),
      ).toBeVisible();
      await expect(
        page.getByRole('heading', { name: 'Registration retention and activation' }),
      ).toBeVisible();
      await expect(page.getByRole('region', { name: 'Distinct engagement windows' })).toBeVisible();
    }
    for (const width of [360, 390, 430, 1440]) {
      await page.setViewportSize({ width, height: width === 390 ? 844 : 1000 });
      if (await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)) {
        console.log(
          'Visible text overflow',
          await page.evaluate(() =>
            Array.from(document.querySelectorAll('main p,main li,main h1,main h2,main h3'))
              .filter((e) => e.scrollWidth > e.clientWidth)
              .map((e) => ({
                tag: e.tagName,
                className: e.className,
                client: e.clientWidth,
                scroll: e.scrollWidth,
                textLength: e.textContent?.length,
              })),
          ),
        );
        console.log(
          'Overflow diagnostics',
          route,
          width,
          await page.evaluate(() =>
            Array.from(document.querySelectorAll('main,main *'))
              .map((e) => ({
                tag: e.tagName,
                className: e.className,
                width: e.getBoundingClientRect().width,
                right: e.getBoundingClientRect().right,
              }))
              .filter((e) => e.right > innerWidth && e.width > 0)
              .slice(0, 18),
          ),
        );
      }
      await expect
        .poll(
          () => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
          { message: `No page overflow for ${route} at ${width}px` },
        )
        .toBe(true);
      await page.screenshot({
        path: path.join(dir, route.replaceAll('/', '-') + '-' + width + '.png'),
        fullPage: true,
      });
    }
    expect(
      (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
    ).toEqual([]);
  }
  for (const [kind, id] of [
    ['booking', '73400000-0000-0000-0000-000000000001'],
    ['dispute', '73400000-0000-0000-0000-000000000003'],
    ['report', '73400000-0000-0000-0000-000000000002'],
    ['subscription', '73400000-0000-0000-0000-000000000004'],
    ['grant', '73400000-0000-0000-0000-000000000005'],
  ]) {
    await page.goto(`/operations/${kind}/${id}`);
    await expect(page.getByRole('heading', { name: 'Record oversight' })).toBeVisible();
    await expect(page.getByRole('status')).toHaveCount(0);
    await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
    if (kind === 'dispute' || kind === 'report') {
      await page.getByRole('button', { name: 'Load private review context' }).click();
      await expect(page.getByRole('heading', { name: 'Participant statement' })).toBeVisible();
    }
    for (const width of [360, 390, 430, 1440]) {
      await page.setViewportSize({ width, height: width === 390 ? 844 : 1000 });
      await expect
        .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
        .toBe(true);
      await page.screenshot({
        path: path.join(dir, `${kind}-detail-${width}.png`),
        fullPage: true,
      });
    }
  }
  const caseId = await page.evaluate(async (user) => {
    const r = await fetch('/api/backend/operations/cases', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        request_key: crypto.randomUUID(),
        category: 'user',
        resource_id: user,
        priority: 'NORMAL',
      }),
    });
    if (!r.ok) throw new Error('Case fixture failed: ' + r.status);
    return (await r.json()).id;
  }, u(2));
  await page.goto('/support/' + caseId);
  await expect(page.getByRole('heading', { name: 'OPEN', exact: true })).toBeVisible();
  await page.getByLabel('New status').selectOption('ASSIGNED');
  await page.getByRole('button', { name: 'Review transition', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'ASSIGNED', exact: true })).toBeVisible();
  await page
    .getByLabel('Investigation note')
    .fill('Confidential local-only synthetic investigation');
  await page.getByRole('button', { name: 'Append note' }).click();
  await expect(
    page.getByText('Confidential local-only synthetic investigation', { exact: true }),
  ).toBeVisible();
  for (const width of [360, 390, 430, 1440]) {
    await page.setViewportSize({ width, height: width === 390 ? 844 : 1000 });
    await page.screenshot({ path: path.join(dir, `support-detail-${width}.png`), fullPage: true });
  }
  await page.goto('/support');
  const retryKeys: string[] = [],
    retryIds: string[] = [];
  await page.route('**/api/backend/operations/cases', async (route) => {
    if (route.request().method() !== 'POST') return route.continue();
    retryKeys.push(route.request().postDataJSON().request_key);
    const response = await route.fetch();
    expect(response.ok()).toBe(true);
    retryIds.push((await response.json()).id);
    if (retryKeys.length === 1) await route.abort('failed');
    else await route.fulfill({ response });
  });
  await page.getByLabel('Related record UUID').fill(u(2));
  await page.getByRole('button', { name: 'Review case creation' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Create case', exact: true }).click();
  await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toBeVisible();
  await page.getByRole('dialog').getByRole('button', { name: 'Create case', exact: true }).click();
  await expect(page.getByRole('dialog')).toHaveCount(0);
  expect(retryKeys).toHaveLength(2);
  expect(new Set(retryKeys).size).toBe(1);
  expect(new Set(retryIds).size).toBe(1);
  await page.unroute('**/api/backend/operations/cases');
  await page.goto('/analytics/marketplace');
  await page.getByRole('button', { name: 'Review CSV export' }).click();
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Confirm download' }).click();
  const file = await download;
  expect(file.suggestedFilename()).toMatch(/^castly-marketplace-\d{4}-\d{2}-\d{2}\.csv$/);
  const stream = await file.createReadStream();
  let csv = '';
  for await (const chunk of stream!) csv += chunk.toString();
  expect(csv).toContain('day,kind,status,value,suppressed,updated_at');
  expect(csv).not.toContain('Confidential local-only');
  await page.goto('/reports');
  await expect(page.getByRole('cell', { name: 'marketplace', exact: true })).toBeVisible();
  const denied = await page.evaluate(async () => {
    const r = await fetch(
      '/api/backend/operations/directory/booking/00000000-0000-0000-0000-000000000001',
      {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: '{"status":"completed"}',
      },
    );
    return r.status;
  });
  expect(denied).toBe(404);
  const context = await browser.newContext();
  const analyst = await context.newPage();
  await signin(analyst, 'analyst@example.test');
  await expect(analyst.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await analyst.goto('/analytics/finance');
  await expect(analyst.getByRole('alert').filter({ hasText: /\S/ })).toContainText(
    'Permission required',
  );
  expect(
    await analyst.evaluate(
      async () =>
        (await fetch('/api/backend/analytics/finance?from=2026-11-01&until=2026-11-27')).status,
    ),
  ).toBe(403);
  await context.close();

  // Reuse the existing MFA session without weakening authentication budgets.
  const id = await page.evaluate(async (owner) => {
    async function command(path: string, method: string, input: object) {
      const response = await fetch('/api/backend/' + path, {
        method,
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(input),
      });
      if (!response.ok) throw new Error('Synthetic support command failed: ' + response.status);
      return response.json();
    }
    const row = await command('operations/cases', 'POST', {
      request_key: crypto.randomUUID(),
      category: 'user',
      resource_id: owner,
      priority: 'URGENT',
    });
    await command(`operations/cases/${row.id}`, 'PATCH', {
      version: 1,
      status: 'ASSIGNED',
      assigned_to: '00000000-0000-0000-0000-000000000031',
      priority: 'URGENT',
    });
    await command(`operations/cases/${row.id}/notes`, 'POST', {
      request_key: crypto.randomUUID(),
      note: 'Synthetic confidential analysis excluded from owner responses',
    });
    return row.id;
  }, u(2));
  await page.goto('/support/' + id);
  await expect(
    page.getByRole('heading', { name: 'Support SLA and participant conversation' }),
  ).toBeVisible();
  await page
    .getByLabel('Participant-visible support reply', { exact: true })
    .fill('Synthetic human reply visible only to the case owner');
  await page.getByRole('button', { name: 'Review participant reply' }).click();
  const sentReply = page.waitForResponse(
    (response) =>
      response.request().method() === 'POST' &&
      response.url().endsWith(`/operations/cases/${id}/messages`),
  );
  await page
    .getByRole('dialog')
    .getByRole('button', { name: 'Send support reply', exact: true })
    .click();
  expect((await sentReply).status()).toBe(200);
  await expect(page.getByRole('dialog')).toHaveCount(0);
  await expect(
    page
      .getByRole('listitem')
      .filter({ hasText: 'Synthetic human reply visible only to the case owner' }),
  ).toBeVisible();
  const ownerLogin = await page.request.post('http://127.0.0.1:19198/auth/v1/token', {
    data: { email: 'support-owner@example.test', password: 'local-fixture-only' },
  });
  const owner = await ownerLogin.json();
  const endpoint = `http://127.0.0.1:19180/api/v1/support/cases/${id}`;
  const messages = await page.request.get(endpoint + '/messages', {
    headers: { Authorization: 'Bearer ' + owner.access_token },
  });
  expect(messages.ok()).toBe(true);
  const visible = await messages.text();
  expect(visible).toContain('Synthetic human reply');
  expect(visible).not.toContain('confidential analysis');
  expect(visible).not.toContain('sender_id');
  const privacy = await page.request.post(endpoint + '/privacy', {
    headers: { Authorization: 'Bearer ' + owner.access_token },
    data: { request_key: crypto.randomUUID(), kind: 'REDACT_CASE_CONTENT' },
  });
  expect(privacy.ok()).toBe(true);
  await page.goto('/operations/privacy');
  await page.getByLabel('Case UUID', { exact: true }).fill(id);
  await page.getByRole('button', { name: 'Review case privacy', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Review approval', exact: true })).toBeVisible();
  expect(await page.getByRole('button', { name: /purge|execute cleanup/i }).count()).toBe(0);
  for (const width of [360, 390, 430, 1440]) {
    await page.setViewportSize({ width, height: width === 390 ? 844 : 1000 });
    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
      .toBe(true);
    expect(
      (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
    ).toEqual([]);
    await page.screenshot({ path: path.join(dir, `support-privacy-${width}.png`), fullPage: true });
  }
  await page.goto('/operations/review-queue/report');
  await expect(
    page.getByRole('heading', { name: 'Moderation review queue', exact: true }),
  ).toBeVisible();
  const reportRow = page
    .getByRole('row')
    .filter({ hasText: '73400000-0000-0000-0000-000000000002' });
  await reportRow.getByRole('button', { name: 'Review coordination' }).click();
  await page.getByRole('button', { name: 'Create confidential reason case' }).click();
  await expect(page.getByLabel('Authorized case UUID')).not.toHaveValue('');
  await page
    .getByRole('combobox', { name: 'Documented severity', exact: true })
    .selectOption('CRITICAL');
  await page
    .getByLabel('Confidential coordination reason', { exact: true })
    .fill('Synthetic critical review priority; reported allegation is not a finding.');
  await page.getByRole('button', { name: 'Review assignment and severity' }).click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: 'Confirm reviewed coordination' })
    .click();
  await expect(reportRow.getByText('Critical · Human attention', { exact: true })).toBeVisible();
  for (const width of [360, 390, 430, 1440]) {
    await page.setViewportSize({ width, height: width === 390 ? 844 : 1000 });
    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
      .toBe(true);
    expect(
      (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
    ).toEqual([]);
    await page.screenshot({
      path: path.join(dir, `moderation-coordination-${width}.png`),
      fullPage: true,
    });
  }
});

test('purpose-scoped investigation source detail and correlation retain private boundaries', async ({
  page,
}) => {
  await signin(page, 'source-review@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await page.goto('/investigations/sources');
  await expect(
    page.getByRole('heading', { name: 'Investigation sources', exact: true }),
  ).toBeVisible();
  const listingDir =
    process.env.CASTLY_ADMIN_SCREENSHOT_DIR ??
    path.join(process.cwd(), '../artifacts/phase7/m73-m74/screenshots');
  fs.mkdirSync(listingDir, { recursive: true });
  for (const [width, height] of [
    [360, 800],
    [390, 844],
    [430, 932],
    [1440, 1000],
  ]) {
    await page.setViewportSize({ width, height });
    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
      .toBe(true);
    expect(
      (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
    ).toEqual([]);
    await page.screenshot({
      path: path.join(listingDir, `investigations-sources-${width}.png`),
      fullPage: true,
    });
  }
  await page.getByRole('button', { name: 'Inspect source', exact: true }).first().click();
  await expect(
    page.getByRole('heading', { name: 'Recorded source timeline', exact: true }),
  ).toBeVisible();
  await page
    .getByRole('button', { name: 'Review bounded related source observations', exact: true })
    .click();
  await expect(
    page.getByRole('heading', { name: 'Bounded correlated timeline', exact: true }),
  ).toBeVisible();
  await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
  await expect(page.getByText('fixture-private-fingerprint', { exact: false })).toHaveCount(0);
  expect(
    (
      await page.request.post('/api/backend/operations/investigations/sources/access-denials', {
        data: {},
      })
    ).status(),
  ).toBe(404);
  const dir =
    process.env.CASTLY_ADMIN_SCREENSHOT_DIR ??
    path.join(process.cwd(), '../artifacts/phase7/m73-m74/screenshots');
  fs.mkdirSync(dir, { recursive: true });
  for (const [width, height] of [
    [360, 800],
    [390, 844],
    [430, 932],
    [1440, 1000],
  ]) {
    await page.setViewportSize({ width, height });
    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
      .toBe(true);
    expect(
      (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
    ).toEqual([]);
    await page.screenshot({
      path: path.join(dir, `investigation-source-detail-${width}.png`),
      fullPage: true,
    });
  }
});

test('dedicated report templates preserve source contracts, accessible layouts and financial unavailability', async ({
  page,
  browser,
}) => {
  test.setTimeout(240000);
  await signin(page, 'report-review@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await page.getByRole('link', { name: 'Report templates', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Report catalogue', exact: true })).toBeVisible();
  const catalog = await page.request.get('/api/backend/report-templates');
  expect(catalog.status()).toBe(200);
  const definitions = (await catalog.json()).items as {
    id: string;
    title: string;
    columns: { key: string }[];
  }[];
  expect(definitions).toHaveLength(12);
  const dir =
    process.env.CASTLY_ADMIN_SCREENSHOT_DIR ??
    path.join(process.cwd(), '../artifacts/phase7/m73-m74/screenshots');
  fs.mkdirSync(dir, { recursive: true });
  for (const definition of definitions) {
    await page.goto(`/reports/templates/${definition.id}`);
    await expect(page.getByRole('heading', { name: definition.title, exact: true })).toBeVisible();
    await expect(page.getByText('Applied UTC window:', { exact: false })).toBeVisible();
    await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
    await page.getByText('Column definitions', { exact: true }).click();
    for (const column of definition.columns) {
      await expect(
        page.locator('dt').filter({ hasText: new RegExp(`^${column.key.replaceAll('_', ' ')}$`) }),
      ).toHaveCount(1);
    }
    for (const [width, height] of [
      [360, 800],
      [390, 844],
      [430, 932],
      [1440, 1000],
    ]) {
      await page.setViewportSize({ width, height });
      await expect
        .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
        .toBe(true);
      expect(
        (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
      ).toEqual([]);
      await page.screenshot({
        path: path.join(dir, `report-${definition.id}-${width}.png`),
        fullPage: true,
      });
    }
  }
  await page.goto('/reports/templates/verified-financial-metrics');
  await expect(page.getByText('Applied UTC window:', { exact: false })).toBeVisible();
  await expect(page.getByRole('cell', { name: 'UNAVAILABLE', exact: true })).toHaveCount(9);
  await page.getByRole('button', { name: 'Review dedicated CSV export' }).click();
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Confirm dedicated download' }).click();
  const file = await download;
  expect(file.suggestedFilename()).toMatch(/^castly-.*\.csv$/);
  const filePath = await file.path();
  const csv = fs.readFileSync(filePath!, 'utf8');
  expect(csv).toContain('iso_currency');
  expect(csv.match(/UNAVAILABLE/g)).toHaveLength(9);
  expect(csv).not.toContain('purchase_token');
  const context = await browser.newContext();
  const analyst = await context.newPage();
  await signin(analyst, 'analyst@example.test');
  await expect(analyst.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await analyst.getByRole('link', { name: 'Report templates', exact: true }).click();
  await expect(analyst.getByRole('link', { name: /Verified financial metrics/ })).toHaveCount(0);
  expect(
    (
      await analyst.request.get(
        `/api/backend/report-templates/verified-financial-metrics?from=${new Date().toISOString().slice(0, 10)}&until=${new Date().toISOString().slice(0, 10)}`,
      )
    ).status(),
  ).toBe(403);
  await analyst.goto('/reports/templates/user-growth');
  await expect(analyst.getByText('Applied UTC window:', { exact: false })).toBeVisible();
  await expect(analyst.getByRole('button', { name: 'Review dedicated CSV export' })).toBeVisible();
  await context.close();
  const readOnlyContext = await browser.newContext();
  const operations = await readOnlyContext.newPage();
  await signin(operations, 'operations@example.test');
  await expect(operations.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await operations.getByRole('link', { name: 'Report templates', exact: true }).click();
  await expect(
    operations.getByRole('heading', { name: 'Report catalogue', exact: true }),
  ).toBeVisible();
  await operations.goto('/reports/templates/operational-health');
  await expect(operations.getByText('Applied UTC window:', { exact: false })).toBeVisible();
  await expect(operations.getByRole('button', { name: 'Review dedicated CSV export' })).toHaveCount(
    0,
  );
  expect(
    (
      await operations.request.post('/api/backend/report-templates/operational-health/export', {
        data: {
          from: new Date().toISOString().slice(0, 10),
          until: new Date().toISOString().slice(0, 10),
        },
      })
    ).status(),
  ).toBe(403);
  await readOnlyContext.close();
});

test('booking oversight cancellation filters, scoped restriction observations and escalation remain read-only', async ({
  page,
}) => {
  await signin(page, 'booking-review@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await page.goto('/operations/booking');
  await page
    .getByRole('combobox', { name: 'Recorded cancellation code', exact: true })
    .selectOption('SAFETY_CONCERN');
  const filtered = page.waitForResponse(
    (response) =>
      response.url().includes('/api/backend/operations/directory/booking?') &&
      response.url().includes('cancellationCode=SAFETY_CONCERN'),
  );
  await page.getByRole('button', { name: 'Apply filters' }).click();
  expect((await filtered).status()).toBe(200);
  await expect(page.getByText('No matching records.', { exact: true })).toBeVisible();
  await page
    .getByRole('combobox', { name: 'Recorded cancellation code', exact: true })
    .selectOption('');
  await page.getByRole('button', { name: 'Apply filters' }).click();
  const booking = '73400000-0000-0000-0000-000000000001';
  await page.getByRole('link', { name: booking, exact: true }).click();
  await expect(
    page.getByRole('heading', { name: 'Cancellation and participant restrictions' }),
  ).toBeVisible();
  await expect(page.getByText('CLIENT: ACTIVE', { exact: true })).toBeVisible();
  await expect(page.getByText('TALENT: ACTIVE', { exact: true })).toBeVisible();
  const created = await page.request.post('/api/backend/operations/cases', {
    headers: { Origin: 'http://127.0.0.1:3017' },
    data: {
      request_key: crypto.randomUUID(),
      category: 'booking',
      resource_id: booking,
      priority: 'HIGH',
    },
  });
  expect(created.status()).toBe(200);
  const support = await created.json();
  expect(
    (
      await page.request.patch(`/api/backend/operations/cases/${support.id}`, {
        headers: { Origin: 'http://127.0.0.1:3017' },
        data: {
          version: support.version,
          status: 'ESCALATED',
          assigned_to: u(33),
          priority: 'HIGH',
        },
      })
    ).status(),
  ).toBe(200);
  await page.reload();
  await expect(
    page.getByRole('link', { name: `ESCALATED · ${support.id}`, exact: true }),
  ).toBeVisible();
  await expect(page.getByRole('heading', { name: 'requested', exact: true })).toBeVisible();
  const dir =
    process.env.CASTLY_ADMIN_SCREENSHOT_DIR ??
    path.join(process.cwd(), '../artifacts/phase7/m73-m74/screenshots');
  fs.mkdirSync(dir, { recursive: true });
  for (const [width, height] of [
    [360, 800],
    [390, 844],
    [430, 932],
    [1440, 1000],
  ]) {
    await page.setViewportSize({ width, height });
    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
      .toBe(true);
    expect(
      (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
    ).toEqual([]);
    await page.screenshot({
      path: path.join(dir, `booking-oversight-${width}.png`),
      fullPage: true,
    });
  }
});

test('effective executive inventory distinguishes reviewed talent, access and unavailable paid membership', async ({
  page,
  browser,
}) => {
  test.setTimeout(90000);
  await signin(page, 'executive-review@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  const dir =
    process.env.CASTLY_ADMIN_SCREENSHOT_DIR ??
    path.join(process.cwd(), '../artifacts/phase7/m73-m74/screenshots');
  fs.mkdirSync(dir, { recursive: true });
  for (const route of ['executive', 'growth']) {
    await page.goto(`/analytics/${route}`);
    await expect(
      page.getByRole('heading', { name: 'Effective executive inventory', exact: true }),
    ).toBeVisible();
    await expect(
      page.getByRole('heading', { name: 'Retained registration growth', exact: true }),
    ).toBeVisible();
    await expect(
      page.getByRole('img', { name: 'Retained registration growth', exact: true }),
    ).toBeVisible();
    await page.getByText('Accessible retained registration growth data', { exact: true }).click();
    await expect(
      page.getByRole('heading', { name: 'Consented activation funnel', exact: true }).first(),
    ).toBeVisible();
    const verified = page.getByRole('article').filter({
      has: page.getByRole('heading', { name: 'effectively verified talent', exact: true }),
    });
    await expect(verified.locator('strong')).toHaveText('5');
    const paid = page.getByRole('article').filter({
      has: page.getByRole('heading', { name: 'verified paying subscribers', exact: true }),
    });
    await expect(paid).toContainText('UNAVAILABLE');
    await expect(paid.locator('strong')).toHaveText('—');
    await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
    for (const [width, height] of [
      [360, 800],
      [390, 844],
      [430, 932],
      [1440, 1000],
    ]) {
      await page.setViewportSize({ width, height });
      await expect
        .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
        .toBe(true);
      expect(
        (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
      ).toEqual([]);
      await page.screenshot({
        path: path.join(dir, `effective-${route}-${width}.png`),
        fullPage: true,
      });
    }
  }
  const context = await browser.newContext();
  const analyst = await context.newPage();
  await signin(analyst, 'analyst@example.test');
  await expect(analyst.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  await analyst.goto('/analytics/executive');
  const access = analyst
    .getByRole('article')
    .filter({ has: analyst.getByRole('heading', { name: 'active creator access', exact: true }) });
  await expect(access).toContainText('NOT_AUTHORIZED');
  await expect(access.locator('strong')).toHaveText('—');
  await context.close();
});

async function captureFinalResponsive(page: Page, label: string) {
  const dir =
    process.env.CASTLY_ADMIN_SCREENSHOT_DIR ??
    path.join(process.cwd(), '../artifacts/phase7/m73-m74/screenshots');
  fs.mkdirSync(dir, { recursive: true });
  for (const [width, height] of [
    [360, 800],
    [390, 844],
    [430, 932],
    [1440, 1000],
  ]) {
    await page.setViewportSize({ width, height });
    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
      .toBe(true);
    expect(
      (await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations,
    ).toEqual([]);
    await page.screenshot({ path: path.join(dir, `${label}-${width}.png`), fullPage: true });
  }
}

test('final lifecycle analytics preserve real contracts, privacy and financial unavailability', async ({
  page,
  browser,
}) => {
  test.setTimeout(120000);
  await signin(page, 'final-analytics@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  const today = new Date().toISOString().slice(0, 10);
  const period = `from=${today}&until=${today}`;
  const trustResponse = await page.request.get(`/api/backend/analytics/trust?${period}`);
  expect(trustResponse.status()).toBe(200);
  const trust = await trustResponse.json();
  expect(trust.lifecycle_timing).toMatchObject({
    status: 'AVAILABLE_WITH_SOURCE_LIMITATIONS',
    period: { from: today, until: today },
  });
  expect(Array.isArray(trust.lifecycle_timing.rows)).toBe(true);
  expect(trust.lifecycle_timing.overdue_appeals).toMatchObject({ status: 'PROSPECTIVE_COVERAGE' });
  expect(trust.lifecycle_timing.overdue_appeals.coverage_started_at).toEqual(expect.any(String));
  for (const point of trust.lifecycle_timing.overdue_appeals.rows) {
    if (point.metric.status === 'UNAVAILABLE' || point.metric.status === 'SUPPRESSED')
      expect(point.metric.value).toBeNull();
  }
  expect(trust.lifecycle_timing.rows.length).toBeGreaterThan(0);
  for (const row of trust.lifecycle_timing.rows) {
    expect([
      'verification',
      'moderation',
      'dispute',
      'support',
      'investigation',
      'appeal',
    ]).toContain(row.kind);
    expect(row).not.toHaveProperty('subject_id');
    expect(row).not.toHaveProperty('source_id');
    for (const metric of Object.values(row.metrics) as { status: string; value: unknown }[]) {
      if (metric.status === 'SUPPRESSED' || metric.status === 'UNAVAILABLE')
        expect(metric.value).toBeNull();
    }
  }
  const financeResponse = await page.request.get(`/api/backend/analytics/finance?${period}`);
  expect(financeResponse.status()).toBe(200);
  const finance = await financeResponse.json();
  expect(finance.subscription_lifecycle).toMatchObject({
    definition_version: 'subscription.lifecycle.v1',
    status: 'AVAILABLE',
  });
  for (const name of [
    'paid_churn',
    'paid_retention',
    'free_to_paid_conversion',
    'verified_paid_subscribers',
  ])
    expect(finance.subscription_lifecycle.metrics[name]).toMatchObject({
      status: 'UNAVAILABLE',
      value: null,
    });
  for (const row of finance.subscription_lifecycle.cohorts) {
    expect(row).not.toHaveProperty('user_id');
    expect(row).not.toHaveProperty('token_hash');
    if (row.availability === 'SUPPRESSED') {
      expect(row.grants).toBeNull();
      expect(row.owners).toBeNull();
    }
  }
  await page.goto('/analytics/trust');
  await expect(
    page.getByRole('heading', { name: 'Recorded operational timing', exact: true }),
  ).toBeVisible();
  await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
  await expect(
    page.getByRole('heading', { name: 'Recorded overdue appeal trends', exact: true }),
  ).toBeVisible();
  await captureFinalResponsive(page, 'final-trust-timing');
  await page.goto('/analytics/finance');
  await expect(
    page.getByRole('heading', { name: 'Subscription lifecycle cohorts', exact: true }),
  ).toBeVisible();
  await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
  await captureFinalResponsive(page, 'final-subscription-lifecycle');
  const context = await browser.newContext();
  const analyst = await context.newPage();
  await signin(analyst, 'analyst@example.test');
  await expect(analyst.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  expect((await analyst.request.get(`/api/backend/analytics/finance?${period}`)).status()).toBe(
    403,
  );
  const denied = await analyst.request.get(
    `/api/backend/report-templates/subscription-performance?${period}`,
  );
  expect(denied.status()).toBe(403);
  await context.close();
});

test('maintenance status remains read-only, permission-scoped and disabled by default', async ({
  page,
  browser,
}) => {
  test.setTimeout(120000);
  await signin(page, 'maintenance-review@example.test');
  await expect(page.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  const recoveryResponse = await page.request.get('/api/backend/operations/recovery-status');
  expect(recoveryResponse.status()).toBe(200);
  const recovery = await recoveryResponse.json();
  expect(Array.isArray(recovery.definitions)).toBe(true);
  expect(Array.isArray(recovery.runs)).toBe(true);
  expect(recovery.scope).toEqual(expect.any(String));
  const archiveResponse = await page.request.get('/api/backend/operations/archive-status');
  expect(archiveResponse.status()).toBe(200);
  const archive = await archiveResponse.json();
  expect(archive).toMatchObject({
    definition_version: 'retention.archive.v1',
    status: 'DISABLED',
    worker_enabled: false,
    policy_approved: false,
  });
  expect(archive.audit_archive.source_retirement_status).not.toBe('ENABLED');
  expect(archive.anonymous_retirement).toMatchObject({
    linked_personal_analytics_excluded: true,
    financial_business_records_excluded: true,
  });
  for (const path of ['recovery-status', 'archive-status']) {
    expect(
      (await page.request.post(`/api/backend/operations/${path}`, { data: {} })).status(),
    ).toBe(404);
    expect((await page.request.get(`/api/backend/operations/${path}/execute`)).status()).toBe(404);
  }
  await page.goto('/operations');
  await expect(
    page.getByRole('heading', { name: 'Projection recovery status', exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole('heading', { name: 'Versioned definitions', exact: true }),
  ).toBeVisible();
  await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
  await captureFinalResponsive(page, 'final-operations-recovery');
  await page.goto('/operations/privacy');
  await expect(
    page.getByRole('heading', { name: 'Archive and retention status', exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole('heading', { name: 'Immutable audit preservation', exact: true }),
  ).toBeVisible();
  await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toHaveCount(0);
  await expect(
    page.getByText(`Unresolved archive artifacts: ${archive.audit_archive.unresolved_artifacts}.`, {
      exact: false,
    }),
  ).toBeVisible();
  await captureFinalResponsive(page, 'final-privacy-archive');
  const context = await browser.newContext();
  const analyst = await context.newPage();
  await signin(analyst, 'analyst@example.test');
  await expect(analyst.getByRole('heading', { name: 'Administrator overview' })).toBeVisible();
  expect((await analyst.request.get('/api/backend/operations/archive-status')).status()).toBe(403);
  expect((await analyst.request.get('/api/backend/operations/recovery-status')).status()).toBe(403);
  await context.close();
});
