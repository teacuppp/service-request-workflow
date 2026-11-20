import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { after, before, test } from 'node:test';
import { preview } from 'vite';

const require = createRequire(import.meta.url);
const { chromium } = require(process.env.PLAYWRIGHT_MODULE ?? 'playwright');

const ticket = {
  id: 12102, title: 'Meeting room display', description: 'The screen goes dark.\nTested a spare cable.',
  categoryId: 2, createdBy: 12001, status: 'Resolved', createdAt: '2026-01-02T08:00:00Z',
};
const sameTime = '2026-01-02T10:00:00.123456Z';
const events = [
  { id: 9, ticketId: 12102, changedBy: 12004, fromStatus: 'In Progress', toStatus: 'Resolved', changedAt: sameTime },
  { id: 8, ticketId: 12102, changedBy: 12003, fromStatus: 'New', toStatus: 'In Progress', changedAt: sameTime },
];
const session = { actorId: 12001, role: 'REQUESTER' };
const detailPath = '/api/tickets/12102';
const historyPath = detailPath + '/history';

let browser, server, origin;

before(async () => {
  server = await preview({ preview: { host: '127.0.0.1', port: 0, strictPort: true } });
  origin = `http://127.0.0.1:${server.httpServer.address().port}`;
  browser = await chromium.launch({
    executablePath: process.env.CHROME_EXECUTABLE,
    headless: true, chromiumSandbox: true, timeout: 15000,
  });
});

after(async () => {
  await browser?.close();
  if (server) await new Promise((resolve) => server.httpServer.close(resolve));
});

function browserTest(title, run, viewport) {
  test(title, { timeout: 20000 }, async () => {
    const context = await browser.newContext({ viewport, serviceWorkers: 'block' });
    try {
      await context.route('**/*', (route) => new URL(route.request().url()).origin === origin
        ? route.continue() : route.abort());
      const page = await context.newPage();
      page.setDefaultTimeout(6000);
      const calls = [];
      const responses = new Map([
        ['/api/session', { json: session }],
        ['/api/tickets', { json: [ticket] }],
        [detailPath, { json: ticket }],
        [historyPath, { json: events }],
      ]);
      await page.route('**/api/**', async (route) => {
        const { pathname } = new URL(route.request().url());
        calls.push([route.request().method(), pathname]);
        const response = responses.get(pathname);
        if (typeof response === 'function') await response(route);
        else await route.fulfill(response ?? { status: 404, json: {} });
      });
      await page.route('**/login', (route) => route.fulfill({ body: '<h1>Sign in</h1>', contentType: 'text/html' }));
      await run(page, calls, responses);
    } finally {
      await context.close();
    }
  });
}

const showDetail = (page) => page.goto(origin + '/tickets/12102');
const title = (page) => page.getByRole('heading', { name: ticket.title, exact: true });

browserTest('direct route requests the exact detail and history URLs and renders all detail fields', async (page, calls) => {
  await showDetail(page);
  await title(page).waitFor();
  await page.getByText('Account #12004', { exact: false }).waitFor();
  assert.deepEqual(calls, [['GET', '/api/session'], ['GET', detailPath], ['GET', historyPath]]);
  const info = page.getByRole('region', { name: 'Ticket information' });
  assert.deepEqual(await info.locator('dd').allTextContents(), ['2', '12001', await info.locator('time').textContent()]);
  assert.equal(await info.locator('time').getAttribute('datetime'), ticket.createdAt);
  assert.equal(await page.locator('.ticket-description').textContent(), ticket.description);
  assert.equal(await page.locator('.ticket-detail .status').textContent(), ticket.status);
  assert.equal(await page.locator('.ticket-detail .ticket-id').textContent(), '#12102');
});

browserTest('status history shows the transitions oldest first, preserving timestamp ties', async (page) => {
  await showDetail(page);
  await page.getByText('Account #12004', { exact: false }).waitFor();
  const timeline = page.locator('.status-timeline li');
  assert.deepEqual(await timeline.locator('.status').allTextContents(), ['New', 'In Progress', 'In Progress', 'Resolved']);
  assert.deepEqual(await timeline.locator('time').evaluateAll((nodes) => nodes.map((n) => n.dateTime)), [sameTime, sameTime]);
});

browserTest('detail and history show their own loading states; empty history shows no fabricated event', async (page, calls, responses) => {
  const detail = Promise.withResolvers();
  const history = Promise.withResolvers();
  responses.set(detailPath, async (route) => {
    await detail.promise;
    await route.fulfill({ json: ticket });
  });
  responses.set(historyPath, async (route) => {
    await history.promise;
    await route.fulfill({ json: [] });
  });
  await showDetail(page);
  await page.getByText('Loading ticket…').waitFor();
  detail.resolve();
  await page.getByText('Loading status history…').waitFor();
  history.resolve();
  await page.getByText('No status changes yet.').waitFor();
  assert.equal(await page.locator('.status-timeline li').count(), 0);
});

browserTest('session 401 redirects to the Spring login path before a detail request', async (page, calls, responses) => {
  responses.set('/api/session', { status: 401, json: {} });
  await showDetail(page);
  await page.waitForURL(origin + '/login');
  assert.deepEqual(calls, [['GET', '/api/session']]);
  assert.equal(await title(page).count(), 0);
});

browserTest('a history 401 clears already loaded details and redirects to login', async (page, calls, responses) => {
  responses.set(historyPath, { status: 401, json: {} });
  await showDetail(page);
  await page.waitForURL(origin + '/login');
  assert.equal(await title(page).count(), 0);
  assert.ok(calls.some(([, path]) => path === detailPath));
});

browserTest('detail 404 is one unavailable state and does not request history', async (page, calls, responses) => {
  responses.set(detailPath, { status: 404, json: { detail: 'private server detail' } });
  await showDetail(page);
  await page.getByRole('heading', { name: 'Ticket unavailable' }).waitFor();
  assert.equal(await title(page).count(), 0);
  assert.equal(await page.getByText('private server detail').count(), 0);
  assert.ok(!calls.some(([, path]) => path === historyPath));
});

browserTest('history failure leaves details visible and retries history alone', async (page, calls, responses) => {
  responses.set(historyPath, { status: 503, json: {} });
  await showDetail(page);
  await page.getByRole('alert').waitFor();
  assert.ok(await title(page).isVisible());
  responses.set(historyPath, { json: [] });
  await page.getByRole('button', { name: 'Retry history' }).click();
  await page.getByText('No status changes yet.').waitFor();
  assert.equal(calls.filter(([, path]) => path === detailPath).length, 1);
  assert.equal(calls.filter(([, path]) => path === historyPath).length, 2);
});

browserTest('detail failure can retry and then load the history', async (page, calls, responses) => {
  responses.set(detailPath, { status: 503, json: {} });
  await showDetail(page);
  await page.getByRole('alert').waitFor();
  responses.set(detailPath, { json: ticket });
  await page.getByRole('button', { name: 'Retry ticket' }).click();
  await title(page).waitFor();
  await page.getByText('Account #12004', { exact: false }).waitFor();
  assert.equal(calls.filter(([, path]) => path === detailPath).length, 2);
});

browserTest('Dashboard link, detail refresh, browser back and visible dashboard link work', async (page) => {
  await page.goto(origin);
  await page.getByRole('link', { name: ticket.title }).click();
  await page.waitForURL(origin + '/tickets/12102');
  await title(page).waitFor();
  await page.reload();
  await title(page).waitFor();
  await page.goBack();
  await page.waitForURL(origin + '/');
  await page.getByRole('link', { name: ticket.title }).click();
  await page.getByRole('link', { name: 'Back to Dashboard' }).click();
  await page.waitForURL(origin + '/');
});

browserTest('leaving an in-flight detail aborts the old request and cannot render it on another ticket', async (page, calls, responses) => {
  await page.addInitScript(() => {
    const fetchOriginal = window.fetch;
    window.fetch = (path, options) => {
      if (path === '/api/tickets/12102') {
        options.signal.addEventListener('abort', () => sessionStorage.setItem('firstDetailAborted', 'yes'));
      }
      return fetchOriginal(path, options);
    };
  });
  let oldReply;
  responses.set(detailPath, (route) => new Promise((resolve) => {
    oldReply = () => resolve(route.fulfill({ json: ticket }).catch(() => {}));
  }));
  responses.set('/api/tickets/12101', { json: { ...ticket, id: 12101, title: 'Second ticket' } });
  responses.set('/api/tickets/12101/history', { json: [] });
  const pending = page.waitForRequest((request) => request.url().endsWith(detailPath));
  await showDetail(page);
  await pending;
  await page.goto(origin + '/tickets/12101');
  oldReply?.();
  await page.getByRole('heading', { name: 'Second ticket' }).waitFor();
  assert.equal(await page.evaluate(() => sessionStorage.getItem('firstDetailAborted')), 'yes');
  assert.equal(await title(page).count(), 0);
});

browserTest('mobile layout displays detail and timeline without horizontal overflow', async (page) => {
  await showDetail(page);
  await page.getByText('Account #12004', { exact: false }).waitFor();
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
}, { width: 375, height: 812 });

const writerSession = (role = 'REQUESTER') => ({
  ...session, writerProfile: true, role,
  csrf: { parameterName: '_csrf', headerName: 'X-CSRF-TOKEN', token: 'mock-only' },
});
const categoryPath = '/api/categories';
const statusPath = detailPath + '/status';
const sampleCategories = [{ id: 2, name: 'Facilities' }, { id: 3, name: 'IT Support' }];
const createRoute = originPath => originPath + '/tickets/new';

async function fillCreateForm(page) {
  await page.getByLabel('Title').fill('  New lamp  ');
  await page.getByLabel('Description').fill('Broken bulb');
  await page.getByLabel('Category').selectOption('2');
}

browserTest('requester enters creation from Dashboard; categories load and invalid fields block POST', async (page, calls, responses) => {
  responses.set('/api/session', { json: writerSession() });
  responses.set(categoryPath, { json: sampleCategories });
  await page.goto(origin);
  await page.getByRole('link', { name: 'Create ticket' }).click();
  await page.waitForURL(createRoute(origin));
  await page.getByLabel('Category').waitFor();
  assert.deepEqual(await page.getByLabel('Category').locator('option').allTextContents(),
    ['Select a category', 'Facilities', 'IT Support']);
  await page.getByRole('button', { name: 'Submit ticket' }).click();
  assert.equal(await page.getByRole('alert').count(), 3);
  assert.ok(!calls.some(([method]) => method === 'POST'));
}, { width: 375, height: 812 });

browserTest('administrator and read-only sessions do not expose the creation workflow', async (page, calls, responses) => {
  for (const actor of [writerSession('ADMINISTRATOR'), session]) {
    responses.set('/api/session', { json: actor });
    await page.goto(origin);
    await page.getByRole('link', { name: ticket.title }).waitFor();
    assert.equal(await page.getByRole('link', { name: 'Create ticket' }).count(), 0);
    await page.goto(createRoute(origin));
    await page.getByText('Ticket creation is unavailable to this account.').waitFor();
    assert.equal(await page.getByRole('button', { name: 'Submit ticket' }).count(), 0);
  }
  assert.ok(!calls.some(([, path]) => path === categoryPath));
});

browserTest('creation sends only three fields with the session CSRF header and navigates to the returned ticket', async (page, calls, responses) => {
  responses.set('/api/session', { json: writerSession() });
  responses.set(categoryPath, { json: sampleCategories });
  const newTicket = { ...ticket, id: 13001, title: 'New lamp', description: 'Broken bulb', status: 'New' };
  responses.set('/api/tickets/13001', { json: newTicket });
  responses.set('/api/tickets/13001/history', { json: [] });
  const seen = Promise.withResolvers();
  const accept = Promise.withResolvers();
  responses.set('/api/tickets', async (route) => {
    const req = route.request();
    seen.resolve([req.method(), req.postDataJSON(), req.headers()['x-csrf-token']]);
    await accept.promise;
    await route.fulfill({ status: 201, json: newTicket });
  });
  await page.goto(createRoute(origin));
  await fillCreateForm(page);
  await page.getByRole('button', { name: 'Submit ticket' }).click();
  assert.deepEqual(await seen.promise, ['POST', { title: 'New lamp', description: 'Broken bulb', categoryId: 2 }, 'mock-only']);
  assert.ok(await page.getByRole('button', { name: 'Submitting…' }).isDisabled());
  await page.locator('form').evaluate((f) => f.requestSubmit());
  accept.resolve();
  await page.waitForURL(origin + '/tickets/13001');
  await page.getByRole('heading', { name: 'New lamp' }).waitFor();
  assert.equal(calls.filter(([method]) => method === 'POST').length, 1);
});

browserTest('creation renders server field validation and permits correction', async (page, calls, responses) => {
  responses.set('/api/session', { json: writerSession() });
  responses.set(categoryPath, { json: sampleCategories });
  responses.set('/api/tickets', { status: 400, json: { errors: { categoryId: 'Category does not exist.' } } });
  await page.goto(createRoute(origin));
  await fillCreateForm(page);
  await page.getByRole('button', { name: 'Submit ticket' }).click();
  await page.getByText('Category does not exist.').waitFor();
  assert.equal(await page.getByLabel('Category').getAttribute('aria-invalid'), 'true');
  assert.ok(await page.getByRole('button', { name: 'Submit ticket' }).isEnabled());
});

browserTest('requester sees no status action even in Writer profile', async (page, calls, responses) => {
  responses.set('/api/session', { json: writerSession() });
  responses.set(detailPath, { json: { ...ticket, status: 'New' } });
  await showDetail(page);
  await title(page).waitFor();
  assert.equal(await page.getByRole('button', { name: 'Start Work' }).count(), 0);
});

browserTest('administrator transitions only to the next state, refreshing detail and history after each 200', async (page, calls, responses) => {
  const actor = writerSession('ADMINISTRATOR');
  actor.csrf.headerName = 'X-Workspace-CSRF';
  responses.set('/api/session', { json: actor });
  let savedStatus = 'New';
  let savedHistory = [];
  const patches = [];
  const first = Promise.withResolvers();
  const arrived = Promise.withResolvers();
  responses.set(detailPath, (route) => route.fulfill({ json: { ...ticket, status: savedStatus } }));
  responses.set(historyPath, (route) => route.fulfill({ json: savedHistory }));
  responses.set(statusPath, async (route) => {
    const payload = route.request().postDataJSON();
    assert.deepEqual(Object.keys(payload), ['status']);
    const target = payload.status;
    patches.push([route.request().method(), route.request().headers()['x-workspace-csrf'], target]);
    if (patches.length === 1) {
      arrived.resolve();
      await first.promise;
    }
    savedHistory = [{ ...events[0], id: patches.length, fromStatus: savedStatus, toStatus: target }, ...savedHistory];
    savedStatus = target;
    await route.fulfill({ json: { ...ticket, status: savedStatus } });
  });
  await showDetail(page);
  await page.getByText('No status changes yet.').waitFor();
  await page.getByRole('button', { name: 'Start Work' }).click();
  await arrived.promise;
  assert.ok(await page.getByRole('button', { name: 'Saving status…' }).isDisabled());
  assert.equal(await page.locator('.ticket-detail .ticket-topline .status').textContent(), 'New');
  await page.getByRole('button', { name: 'Saving status…' }).evaluate((b) => b.click());
  first.resolve();
  await page.getByRole('button', { name: 'Resolve' }).waitFor();
  await page.locator('.status-timeline li').first().waitFor();
  await page.getByRole('button', { name: 'Resolve' }).click();
  await page.getByText('Resolved', { exact: true }).first().waitFor();
  await page.waitForFunction(() => document.querySelectorAll('.status-timeline li').length === 2);
  assert.equal(await page.getByRole('button', { name: 'Resolve' }).count(), 0);
  assert.deepEqual(patches, [['PATCH', 'mock-only', 'In Progress'], ['PATCH', 'mock-only', 'Resolved']]);
  assert.equal(calls.filter(([, path]) => path === detailPath).length, 3);
  assert.equal(calls.filter(([, path]) => path === historyPath).length, 3);
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth));
}, { width: 375, height: 812 });

browserTest('administrator 409 requires a refresh before trying another write', async (page, calls, responses) => {
  responses.set('/api/session', { json: writerSession('ADMINISTRATOR') });
  responses.set(detailPath, { json: { ...ticket, status: 'New' } });
  responses.set(statusPath, { status: 409, json: {} });
  await showDetail(page);
  await page.getByRole('button', { name: 'Start Work' }).click();
  await page.getByText('The status has changed or this transition is unavailable. Refresh the ticket.').waitFor();
  assert.equal(await page.getByRole('button', { name: 'Start Work' }).count(), 0);
  responses.set(detailPath, { json: { ...ticket, status: 'In Progress' } });
  await page.getByRole('button', { name: 'Refresh ticket' }).click();
  await page.getByRole('button', { name: 'Resolve' }).waitFor();
  assert.equal(await page.locator('.ticket-detail .ticket-topline .status').textContent(), 'In Progress');
  assert.equal(calls.filter(([method]) => method === 'PATCH').length, 1);
});

for (const [label, response, message] of [
  ['transport failure', (route) => route.abort(), 'The result could not be confirmed.'],
  ['HTTP 401', { status: 401, json: {} }, 'Your session expired.'],
  ['HTTP 403', { status: 403, json: {} }, 'The request was denied.'],
  ['HTTP 503', { status: 503, json: {} }, 'The service is unavailable.'],
  ['unexpected HTTP 200', { status: 200, json: { ...ticket, id: 13001 } }, 'The result could not be confirmed.'],
  ['HTTP 201 with invalid ID', { status: 201, json: { ...ticket, id: -1 } }, 'The result could not be confirmed.'],
]) {
  browserTest(`creation preserves fields and blocks repeat after ${label}`, async (page, calls, responses) => {
    responses.set('/api/session', { json: writerSession() });
    responses.set(categoryPath, { json: sampleCategories });
    responses.set('/api/tickets', response);
    await page.goto(createRoute(origin));
    await fillCreateForm(page);
    await page.getByRole('button', { name: 'Submit ticket' }).click();
    await page.getByRole('alert').filter({ hasText: message }).waitFor();
    assert.equal(await page.getByLabel('Title').inputValue(), '  New lamp  ');
    assert.equal(await page.getByLabel('Description').inputValue(), 'Broken bulb');
    assert.equal(await page.getByLabel('Category').inputValue(), '2');
    assert.ok(await page.getByRole('button', { name: 'Submit ticket' }).isDisabled());
    await page.locator('form').evaluate((form) => form.requestSubmit());
    assert.equal(calls.filter(([method]) => method === 'POST').length, 1);
    assert.equal(page.url(), createRoute(origin));
  });
}

browserTest('creation retries a failed category read and leaves submission unavailable when empty', async (page, calls, responses) => {
  responses.set('/api/session', { json: writerSession() });
  responses.set(categoryPath, { status: 503, json: {} });
  await page.goto(createRoute(origin));
  await page.getByText('Categories could not be loaded.').waitFor();
  responses.set(categoryPath, { json: [] });
  await page.getByRole('button', { name: 'Retry categories' }).click();
  await page.getByText('No categories are available.').waitFor();
  assert.equal(await page.getByRole('button', { name: 'Submit ticket' }).count(), 0);
  assert.equal(calls.filter(([method, url]) => method === 'GET' && url === categoryPath).length, 2);
});

for (const code of [403, 500, 503]) {
  browserTest(`administrator PATCH ${code} keeps current detail and history without re-sending`, async (page, calls, responses) => {
    responses.set('/api/session', { json: writerSession('ADMINISTRATOR') });
    responses.set(detailPath, { json: { ...ticket, status: 'New' } });
    responses.set(historyPath, { json: [] });
    responses.set(statusPath, { status: code, json: {} });
    await showDetail(page);
    await page.getByText('No status changes yet.').waitFor();
    await page.getByRole('button', { name: 'Start Work' }).click();
    await page.getByRole('alert').filter({ hasText: code === 403 ? 'The status change was denied' : 'The result could not be confirmed' }).waitFor();
    assert.equal(page.url(), origin + '/tickets/12102');
    assert.equal(await page.locator('.ticket-detail .ticket-topline .status').textContent(), 'New');
    assert.ok(await page.getByText('No status changes yet.').isVisible());
    assert.equal(await page.getByRole('button', { name: 'Start Work' }).count(), 0);
    assert.equal(calls.filter(([method]) => method === 'PATCH').length, 1);
    assert.equal(calls.filter(([, path]) => path === detailPath).length, 1);
    assert.equal(calls.filter(([, path]) => path === historyPath).length, 1);
  });
}

browserTest('administrator PATCH 401 ends the visible session and opens sign-in', async (page, calls, responses) => {
  responses.set('/api/session', { json: writerSession('ADMINISTRATOR') });
  responses.set(detailPath, { json: { ...ticket, status: 'New' } });
  responses.set(statusPath, { status: 401, json: {} });
  await showDetail(page);
  await page.getByRole('button', { name: 'Start Work' }).click();
  await page.waitForURL(origin + '/login');
  await page.getByRole('heading', { name: 'Sign in' }).waitFor();
  assert.equal(await title(page).count(), 0);
  assert.equal(calls.filter(([method]) => method === 'PATCH').length, 1);
});

browserTest('administrator PATCH 404 clears the old detail and keeps the current route', async (page, calls, responses) => {
  responses.set('/api/session', { json: writerSession('ADMINISTRATOR') });
  responses.set(detailPath, { json: { ...ticket, status: 'New' } });
  responses.set(statusPath, { status: 404, json: {} });
  await showDetail(page);
  await page.getByRole('button', { name: 'Start Work' }).click();
  await page.getByRole('heading', { name: 'Ticket unavailable' }).waitFor();
  assert.equal(page.url(), origin + '/tickets/12102');
  assert.equal(await title(page).count(), 0);
  assert.equal(calls.filter(([method]) => method === 'PATCH').length, 1);
});
