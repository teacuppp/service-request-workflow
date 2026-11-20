import type { Category, NewTicket, Session, StatusHistoryEvent, Ticket } from '../types/api';
import { getJson, writeJson } from './client';

export function getTickets(signal: AbortSignal) {
  return getJson<Ticket[]>('/api/tickets', signal);
}

export function getTicket(ticketId: string, signal: AbortSignal) {
  return getJson<Ticket>(`/api/tickets/${encodeURIComponent(ticketId)}`, signal);
}

export function getTicketHistory(ticketId: string, signal: AbortSignal) {
  return getJson<StatusHistoryEvent[]>(`/api/tickets/${encodeURIComponent(ticketId)}/history`, signal);
}

export function getCategories(signal: AbortSignal) {
  return getJson<Category[]>('/api/categories', signal);
}

export async function createTicket({ title, description, categoryId }: NewTicket, csrf: Session['csrf']) {
  const ticket = await writeJson<Ticket>('/api/tickets', 'POST', { title, description, categoryId }, csrf, 201);
  if (!Number.isSafeInteger(ticket?.id) || ticket.id <= 0) {
    throw new Error('The created ticket ID could not be confirmed.');
  }
  return ticket;
}

export function updateTicketStatus(ticketId: string, status: Ticket['status'], csrf: Session['csrf']) {
  return writeJson<Ticket>(`/api/tickets/${encodeURIComponent(ticketId)}/status`, 'PATCH', { status }, csrf);
}
