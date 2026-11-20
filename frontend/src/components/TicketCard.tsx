import type { Ticket } from '../types/api';
import { TicketStatus, TicketTime } from './TicketPresentation';

export function TicketCard({ ticket }: { ticket: Ticket }) {
  const titleId = `ticket-${ticket.id}-title`;
  return (
    <article className="ticket-card" aria-labelledby={titleId}>
      <div className="ticket-topline">
        <span className="ticket-id">#{ticket.id}</span>
        <TicketStatus status={ticket.status} />
      </div>
      <h3 id={titleId}><a href={`/tickets/${ticket.id}`}>{ticket.title}</a></h3>
      <dl className="ticket-meta">
        <div><dt>Category ID</dt><dd>{ticket.categoryId}</dd></div>
        <div>
          <dt>Created (HKT)</dt>
          <dd><TicketTime value={ticket.createdAt} /></dd>
        </div>
      </dl>
    </article>
  );
}
