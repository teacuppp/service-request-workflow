import type { Session } from '../types/api';

export function Header({ session, isDashboard = true }: { session: Session | null; isDashboard?: boolean }) {
  return (
    <header className="site-header">
      <div className="container header-inner">
        <a className="brand" href="/" aria-label="Service Desk home">
          <span className="brand-mark" aria-hidden="true">SD</span>
          <span>Service Desk<span className="brand-caption">Workplace support</span></span>
        </a>
        <nav className="site-nav" aria-label="Main navigation">
          <a href="/" aria-current={isDashboard ? 'page' : undefined}>Tickets</a>
          {session && <a href="/logout">Sign out</a>}
        </nav>
      </div>
    </header>
  );
}
