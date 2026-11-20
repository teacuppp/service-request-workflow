import type { Ticket } from '../types/api';

const statusClasses: Record<Ticket['status'], string> = {
  New: 'status-new',
  'In Progress': 'status-progress',
  Resolved: 'status-resolved',
};

const dateFormat = new Intl.DateTimeFormat('en-HK', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Hong_Kong',
});

export function TicketStatus({ status }: { status: Ticket['status'] }) {
  return (
    <span className={`status ${statusClasses[status] ?? ''}`}>
      <span className="status-dot" aria-hidden="true" />
      {status}
    </span>
  );
}

export function TicketTime({ value }: { value: string }) {
  return <time dateTime={value}>{dateFormat.format(new Date(value))}</time>;
}
