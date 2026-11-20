import { useEffect, useState } from 'react';
import { ApiError } from '../api/client';
import { getTicketHistory } from '../api/tickets';
import type { StatusHistoryEvent } from '../types/api';
import { TicketStatus, TicketTime } from './TicketPresentation';

type HistoryState =
  | { status: 'loading' | 'unavailable' | 'error' }
  | { status: 'ready'; events: StatusHistoryEvent[] };

export function TicketHistory({ ticketId, onUnauthorized }: { ticketId: string; onUnauthorized: () => void }) {
  const [history, setHistory] = useState<HistoryState>({ status: 'loading' });
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    const leave = () => controller.abort();
    window.addEventListener('pagehide', leave);
    async function load() {
      try {
        const events = await getTicketHistory(ticketId, signal);
        // The server orders by changedAt DESC, id DESC, including timestamp ties.
        if (!signal.aborted) setHistory({ status: 'ready', events: events.slice().reverse() });
      } catch (error) {
        if (signal.aborted) return;
        if (error instanceof ApiError && error.status === 401) {
          onUnauthorized();
        } else {
          setHistory({ status: error instanceof ApiError && error.status === 404 ? 'unavailable' : 'error' });
        }
      }
    }
    void load();
    return () => {
      controller.abort();
      window.removeEventListener('pagehide', leave);
    };
  }, [ticketId, attempt, onUnauthorized]);

  function retry() {
    setHistory({ status: 'loading' });
    setAttempt((value) => value + 1);
  }

  return (
    <section className="ticket-card history-panel" aria-labelledby="history-heading">
      <h2 id="history-heading">Status history</h2>
      {history.status === 'loading' && <p className="history-message" role="status">Loading status history…</p>}
      {history.status === 'unavailable' && <p className="history-message">Status history is unavailable.</p>}
      {history.status === 'error' && (
        <div className="history-message">
          <p role="alert">Status history could not be loaded.</p>
          <button className="button button-secondary" type="button" onClick={retry}>Retry history</button>
        </div>
      )}
      {history.status === 'ready' && (history.events.length === 0
        ? <p className="history-message">No status changes yet.</p>
        : (
          <ol className="status-timeline">
            {history.events.map((event) => (
              <li key={event.id}>
                <div className="status-transition">
                  <TicketStatus status={event.fromStatus} />
                  <span>→</span>
                  <TicketStatus status={event.toStatus} />
                </div>
                <p className="history-message">
                  <TicketTime value={event.changedAt} /> HKT · Account #{event.changedBy}
                </p>
              </li>
            ))}
          </ol>
        ))}
    </section>
  );
}
