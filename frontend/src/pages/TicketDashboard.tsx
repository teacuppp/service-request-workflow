import { useState } from 'react';
import { TicketCard } from '../components/TicketCard';
import type { Ticket } from '../types/api';

export function TicketDashboard({ tickets }: { tickets: Ticket[] }) {
  const [query, setQuery] = useState('');
  const term = query.trim().toLowerCase().replace(/^#/, '');
  const matches = tickets.filter(({ id, title }) =>
    String(id).includes(term) || title.toLowerCase().includes(term));
  return (
    <section className="tickets-section" aria-labelledby="tickets-heading">
      <div className="section-heading">
        <h2 id="tickets-heading">Tickets <span className="count">{tickets.length}</span></h2>
      </div>
      {tickets.length === 0 ? (
        <p className="list-feedback">No tickets yet.</p>
      ) : (
        <>
          <div className="ticket-search" role="search">
            <label htmlFor="ticket-search">Search loaded tickets</label>
            <input id="ticket-search" type="search" value={query}
              aria-describedby="search-hint" onChange={(event) => setQuery(event.target.value)} />
            <p className="field-hint" id="search-hint">Search this list by ticket number or title.</p>
          </div>
          <p className="result-summary" role="status">{matches.length} of {tickets.length} tickets</p>
          {matches.length === 0 ? (
            <p className="list-feedback">No matching tickets.</p>
          ) : (
            <div className="ticket-grid">
              {matches.map((ticket) => <TicketCard key={ticket.id} ticket={ticket} />)}
            </div>
          )}
        </>
      )}
    </section>
  );
}
