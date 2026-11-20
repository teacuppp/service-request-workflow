import { useCallback, useEffect, useState } from 'react';
import { ApiError } from '../api/client';
import { getSession, redirectToLogin } from '../api/session';
import { getTicket } from '../api/tickets';
import { TicketStatusAction } from '../components/TicketStatusAction';
import { Header } from '../components/Header';
import { TicketHistory } from '../components/TicketHistory';
import { TicketStatus, TicketTime } from '../components/TicketPresentation';
import type { Session, Ticket } from '../types/api';

type DetailState =
  | { status: 'loading' | 'unavailable' | 'error' | 'redirecting' }
  | { status: 'ready'; ticket: Ticket };

export function TicketDetail({ ticketId }: { ticketId?: string }) {
  const [session, setSession] = useState<Session | null>(null);
  const [detail, setDetail] = useState<DetailState>({ status: ticketId ? 'loading' : 'unavailable' });
  const [attempt, setAttempt] = useState(0);

  const expireSession = useCallback(() => {
    setSession(null);
    setDetail({ status: 'redirecting' });
    redirectToLogin();
  }, []);

  useEffect(() => {
    if (!ticketId) return;
    const controller = new AbortController();
    const { signal } = controller;
    const leave = () => controller.abort();
    window.addEventListener('pagehide', leave);

    async function load(id: string) {
      try {
        const actor = await getSession(signal);
        if (signal.aborted) return;
        setSession(actor);
        const ticket = await getTicket(id, signal);
        if (!signal.aborted) setDetail({ status: 'ready', ticket });
      } catch (error) {
        if (signal.aborted) return;
        if (error instanceof ApiError && error.status === 401) {
          expireSession();
        } else {
          setDetail({ status: error instanceof ApiError && error.status === 404 ? 'unavailable' : 'error' });
        }
      }
    }
    void load(ticketId);
    return () => {
      controller.abort();
      window.removeEventListener('pagehide', leave);
    };
  }, [ticketId, attempt, expireSession]);

  useEffect(() => {
    function restore(event: PageTransitionEvent) {
      if (event.persisted) window.location.reload();
    }
    window.addEventListener('pageshow', restore);
    return () => window.removeEventListener('pageshow', restore);
  }, []);

  function retry() {
    setDetail({ status: 'loading' });
    setAttempt((value) => value + 1);
  }

  return (
    <>
      <a className="skip-link" href="#main-content">Skip to content</a>
      <Header session={session} isDashboard={false} />
      <main id="main-content" className="container main-content">
        <a className="back-link" href="/">← Back to Dashboard</a>
        {detail.status === 'loading' && <p className="list-feedback detail-feedback" role="status">Loading ticket…</p>}
        {detail.status === 'redirecting' && <p className="list-feedback detail-feedback" role="status">Opening sign-in…</p>}
        {detail.status === 'unavailable' && (
          <div className="list-feedback detail-feedback">
            <h1>Ticket unavailable</h1>
            <p>This ticket does not exist or is unavailable to your account.</p>
          </div>
        )}
        {detail.status === 'error' && (
          <div className="list-feedback detail-feedback" data-state="error">
            <p role="alert">The ticket could not be loaded.</p>
            <button className="button button-primary" type="button" onClick={retry}>Retry ticket</button>
          </div>
        )}
        {detail.status === 'ready' && ticketId && (
          <>
            <article className="ticket-card ticket-detail">
              <div className="ticket-topline">
                <span className="ticket-id">#{detail.ticket.id}</span>
                <TicketStatus status={detail.ticket.status} />
              </div>
              <h1>{detail.ticket.title}</h1>
              {session?.writerProfile && session.role === 'ADMINISTRATOR' && (
                <TicketStatusAction
                  ticketId={ticketId}
                  status={detail.ticket.status}
                  csrf={session.csrf}
                  onRefresh={retry}
                  onUnauthorized={expireSession}
                  onUnavailable={() => setDetail({ status: 'unavailable' })}
                />
              )}
              <section className="detail-section" aria-labelledby="ticket-information">
                <h2 id="ticket-information">Ticket information</h2>
                <dl className="ticket-meta detail-meta">
                  <div><dt>Category ID</dt><dd>{detail.ticket.categoryId}</dd></div>
                  <div><dt>Created by (account ID)</dt><dd>{detail.ticket.createdBy}</dd></div>
                  <div><dt>Created (HKT)</dt><dd><TicketTime value={detail.ticket.createdAt} /></dd></div>
                </dl>
              </section>
              <section className="detail-section" aria-labelledby="ticket-description">
                <h2 id="ticket-description">Description</h2>
                <p className="ticket-description">{detail.ticket.description}</p>
              </section>
            </article>
            <TicketHistory ticketId={ticketId} onUnauthorized={expireSession} />
          </>
        )}
      </main>
    </>
  );
}
