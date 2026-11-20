import type { Session } from '../types/api';
import { getJson } from './client';

export function getSession(signal: AbortSignal) {
  return getJson<Session>('/api/session', signal);
}

export function redirectToLogin() {
  window.location.replace('/login');
}
