export interface Session {
  actorId: number;
  role: 'REQUESTER' | 'ADMINISTRATOR';
  writerProfile?: boolean;
  csrf: {
    parameterName: string;
    headerName: string;
    token: string;
  };
}

export interface Ticket {
  id: number;
  title: string;
  description: string;
  categoryId: number;
  createdBy: number;
  status: 'New' | 'In Progress' | 'Resolved';
  createdAt: string;
}

export interface StatusHistoryEvent {
  id: number;
  ticketId: number;
  changedBy: number;
  fromStatus: Ticket['status'];
  toStatus: Ticket['status'];
  changedAt: string;
}

export interface Category {
  id: number;
  name: string;
}

export interface NewTicket {
  title: string;
  description: string;
  categoryId: number;
}
