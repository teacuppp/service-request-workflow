import { useEffect, useState } from 'react';
import { ApiError } from './api/client';
import { getSession, redirectToLogin } from './api/session';
import { getTickets } from './api/tickets';
import { Header } from './components/Header';
import { CreateTicketPage } from './pages/CreateTicketPage';
import { TicketDetail } from './pages/TicketDetail';
import { TicketDashboard } from './pages/TicketDashboard';
import type { Session, Ticket } from './types/api';

export function App() {
  const path = window.location.pathname;
  if (path === '/') return <DashboardPage />;
  if (path === '/tickets/new' || path === '/tickets/new/') return <CreateTicketPage />;

  const ticketId = /^\/tickets\/([1-9]\d{0,18})\/?$/.exec(path)?.[1];
  const validId = ticketId && BigInt(ticketId) <= 9223372036854775807n ? ticketId : undefined;
  return <TicketDetail ticketId={validId} key={validId} />;
}

function DashboardPage() {
  const [session, setSession] = useState<Session | null>(null);
  const [tickets, setTickets] = useState<Ticket[]>([]);
  const [state, setState] = useState<'loading' | 'ready' | 'error' | 'redirecting'>('loading');
  const [message, setMessage] = useState('');
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;

    async function load() {
      try {
        const currentSession = await getSession(signal);
        if (signal.aborted) return;
        setSession(currentSession);
        const currentTickets = await getTickets(signal);
        if (signal.aborted) return;
        setTickets(currentTickets);
        setState('ready');
      } catch (error) {
        if (signal.aborted) return;
        if (error instanceof ApiError && error.status === 401) {
          setSession(null);
          setState('redirecting');
          redirectToLogin();
          return;
        }
        setMessage(error instanceof ApiError && error.status === 403
          ? 'You do not have permission to access the ticket list.'
          : 'The ticket list could not be loaded.');
        setState('error');
      }
    }
    void load();
    return () => controller.abort();
  }, [attempt]);

  useEffect(() => {
    function restore(event: PageTransitionEvent) {
      if (event.persisted) window.location.reload();
    }
    window.addEventListener('pageshow', restore);
    return () => window.removeEventListener('pageshow', restore);
  }, []);

  function retry() {
    setState('loading');
    setAttempt((value) => value + 1);
  }

  return (
    <>
      <a className="skip-link" href="#main-content">Skip to content</a>
      <Header session={session} />
      <main id="main-content" className="container main-content">
        <div className="page-heading">
          <div>
            <h1>{session?.role === 'ADMINISTRATOR' ? 'Administrator workspace' : 'Your tickets'}</h1>
            {session && (
              <p className="page-intro">
                Account #{session.actorId} · {session.role === 'ADMINISTRATOR' ? 'Administrator' : 'Requester'}
              </p>
            )}
          </div>
          {session?.writerProfile && session.role === 'REQUESTER' && state === 'ready' && (
            <a className="button button-primary" href="/tickets/new">Create ticket</a>
          )}
        </div>
        {state === 'loading' && <p className="list-feedback" role="status">Loading tickets…</p>}
        {state === 'redirecting' && <p className="list-feedback" role="status">Opening sign-in…</p>}
        {state === 'error' && (
          <div className="list-feedback" data-state="error">
            <p role="alert">{message}</p>
            <button className="button button-primary" type="button" onClick={retry}>Retry</button>
          </div>
        )}
        {state === 'ready' && <TicketDashboard tickets={tickets} />}
      </main>
    </>
  );
}
