import { useRef, useState } from 'react';
import { ApiError } from '../api/client';
import { updateTicketStatus } from '../api/tickets';
import type { Session, Ticket } from '../types/api';

export function TicketStatusAction({
  ticketId, status, csrf, onRefresh, onUnauthorized, onUnavailable,
}: {
  ticketId: string;
  status: Ticket['status'];
  csrf: Session['csrf'];
  onRefresh: () => void;
  onUnauthorized: () => void;
  onUnavailable: () => void;
}) {
  const busy = useRef(false);
  const [updating, setUpdating] = useState(false);
  const [failure, setFailure] = useState('');
  const next = status === 'New' ? 'In Progress' : status === 'In Progress' ? 'Resolved' : undefined;
  if (!next) return null;

  async function update(target: Ticket['status']) {
    if (busy.current || failure) return;
    busy.current = true;
    setUpdating(true);
    try {
      await updateTicketStatus(ticketId, target, csrf);
      onRefresh();
    } catch (error) {
      const code = error instanceof ApiError ? error.status : 0;
      if (code === 401) onUnauthorized();
      else if (code === 404) onUnavailable();
      else if (code === 409) setFailure('The status has changed or this transition is unavailable. Refresh the ticket.');
      else if (code === 403) setFailure('The status change was denied. Refresh the ticket to check your access.');
      else setFailure('The result could not be confirmed. Refresh the ticket before trying again.');
      busy.current = false;
      setUpdating(false);
    }
  }

  return (
    <div className="writer-feedback">
      {failure && <p className="field-error" role="alert">{failure}</p>}
      {failure ? (
        <button className="button button-secondary" type="button" onClick={onRefresh}>Refresh ticket</button>
      ) : (
        <button className="button button-primary" type="button" disabled={updating} onClick={() => void update(next)}>
          {updating ? 'Saving status…' : next === 'In Progress' ? 'Start Work' : 'Resolve'}
        </button>
      )}
    </div>
  );
}
