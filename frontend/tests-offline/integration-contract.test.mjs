import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { createServer } from 'vite';

let vite, api, dashboard, header;
const ticket = {
  id: 101, title: 'Meeting room display', description: 'No signal',
  categoryId: 2, createdBy: 1, status: 'New', createdAt: '2026-01-01T09:00:00Z',
};
const csrf = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-token' };

before(async () => {
  vite = await createServer({ configFile: false, server: { watch: null, ws: false, middlewareMode: true },
    optimizeDeps: { noDiscovery: true, include: [] }, appType: 'custom' });
  api = await vite.ssrLoadModule('/src/api/tickets.ts');
  ({ TicketDashboard: dashboard } = await vite.ssrLoadModule('/src/pages/TicketDashboard.tsx'));
  ({ Header: header } = await vite.ssrLoadModule('/src/components/Header.tsx'));
});
after(async () => { await vite?.close(); });

test('dashboard renders its empty state and links an existing ticket', () => {
  const empty = renderToStaticMarkup(createElement(dashboard, { tickets: [] }));
  assert.match(empty, /No tickets/);
  const populated = renderToStaticMarkup(createElement(dashboard, { tickets: [ticket] }));
  assert.match(populated, /href="\/tickets\/101"/);
  assert.match(populated, /Meeting room display/);
});

test('header has a dashboard link and a sign-out action for a signed-in actor', () => {
  const html = renderToStaticMarkup(createElement(header, { session: { actorId: 1, role: 'REQUESTER', csrf } }));
  assert.match(html, /aria-label="Main navigation"/);
  assert.match(html, /href="\/" aria-current="page"/);
  assert.match(html, /href="\/logout"/);
});

test('ticket API uses relative paths, same-origin credentials and CSRF for writes', async (t) => {
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    calls.push([path, options]);
    return new Response(JSON.stringify(ticket), { status: options.method === 'POST' ? 201 : 200 });
  });
  const signal = new AbortController().signal;
  await api.getTicket('101', signal);
  await api.createTicket({ title: 'A', description: 'B', categoryId: 2, createdBy: 99 }, csrf);
  await api.updateTicketStatus('101', 'In Progress', csrf);
  assert.deepEqual(calls.map(([p, o]) => [p, o.credentials, o.method]), [
    ['/api/tickets/101', 'same-origin', undefined],
    ['/api/tickets', 'same-origin', 'POST'],
    ['/api/tickets/101/status', 'same-origin', 'PATCH'],
  ]);
  assert.equal(calls[0][1].signal, signal);
  assert.equal(calls[1][1].headers['X-CSRF-TOKEN'], csrf.token);
  assert.equal(calls[2][1].headers['X-CSRF-TOKEN'], csrf.token);
  assert.deepEqual(JSON.parse(calls[1][1].body), { title: 'A', description: 'B', categoryId: 2 });
  assert.deepEqual(JSON.parse(calls[2][1].body), { status: 'In Progress' });
});

test('validation, authorization and expired sessions retain distinct status codes', async (t) => {
  const responses = [
    new Response('{"errors":{"title":"Required"}}', { status: 400 }),
    new Response(null, { status: 403 }),
    new Response(null, { status: 401 }),
  ];
  t.mock.method(globalThis, 'fetch', async () => responses.shift());
  await assert.rejects(api.createTicket(ticket, csrf), (error) =>
    error.status === 400 && error.fieldErrors.title === 'Required');
  await assert.rejects(api.getTicket('101', new AbortController().signal), { status: 403 });
  await assert.rejects(api.getTickets(new AbortController().signal), { status: 401 });
});
