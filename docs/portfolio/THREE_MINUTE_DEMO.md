# Three-minute project demonstration

**Setup.** Start LocalDemo and open the sign-in page in two separate browser sessions. Sign in as a requester in one and an administrator in the other. Use a synthetic ticket title such as **Meeting room display flickers**. Keep the same LocalDemo process running as you switch sessions. See the [LocalDemo instructions](../LOCAL_DEMO.md).

### 0:00–0:30 · Problem and scope

[Show the requester dashboard.]

> I built Service Request Workflow, a small internal service desk. It gives staff one place to raise requests and check their progress. An administrator works from a shared queue and records each status change. The application uses Java 21, Spring Boot, Spring Security and a React frontend written in TypeScript. Spring serves the UI and API on the same origin, so they share one browser session.

### 0:30–1:15 · Create a request and explain ownership

[Create a ticket as requester A and open its details. If requester B is already signed in separately, briefly show B's list.]

> I’ll create a ticket for a flickering meeting room display. The request carries the title, description and category. The backend takes the owner from the authenticated user. Requester A can see this ticket in their dashboard and open its details. Requester B has a separate account, and the server scopes the list and detail queries to that account. A request for someone else’s ticket gets the same API response as a missing ticket. Spring Security also requires a current CSRF token for writes.

### 1:15–2:00 · Work the administrator queue

[Switch to the administrator session. Open the new ticket. Select **Start Work**, then show the history row.]

> The administrator can see the shared queue, including the ticket I just created. I’ll start work on it now. The status moves from New to In Progress, and the history shows the previous status, the new status, the actor and the time. The service checks the allowed next state. An invalid transition returns 409. In the database-backed JPA path, the service locks the ticket row and groups the status update and history insert in one transaction.

### 2:00–2:40 · Explain verification and support

[Keep the history visible. Open the testing summary if helpful.]

> For an application support ticket, I’d first check the session and role, then narrow the issue to ownership, request validation, or the transition rule. For example, the API documents 401 for a signed-out request, 404 for a missing or out-of-scope ticket, and 409 for an invalid transition. The historical run passed 353 backend tests, with four MySQL integration tests skipped. There were also 79 loopback HTTP requests through the real Spring routes and security layer, with 66 additional passing assertions.

### 2:40–3:00 · Close with the limits

> This walkthrough uses an in-memory fixture that resets on restart. The public candidate still needs real MySQL transaction, TLS and persistence verification. The Safari review was manual, and the automated Chrome suite remains unrun. My focus here was building a small workflow I could explain from the browser through authorization and service logic to the persistence boundary.
