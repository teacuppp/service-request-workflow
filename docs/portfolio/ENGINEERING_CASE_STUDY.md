# Case study

## Keep the browser integration simple

The original Vite frontend and Spring API could run separately. The packaged application needed bookmarks and refreshes to work with the same authorization controls as API requests. The `packaged-ui` build profile collects the React assets. Spring maps the known frontend page routes explicitly and serves versioned assets separately. The page shell lives outside Spring Boot's default welcome-page directory, which preserves bootstrap behavior.

## Keep security on the server

The browser can display actions based on role, but Spring Security and the service decide what executes. The owner comes from the authenticated principal. Owner-scoped lookups protect both detail and history. Login rotates the session ID and the session API supplies a fresh CSRF value. This design was checked with an independent cookie jar for each role in the HTTP harness.

## Keep a write and its history together

The service takes a pessimistic lock, evaluates the permitted next state, updates the status and writes a history record through the transaction boundary. The offline tests check that orchestration, and the loopback demonstration shows the visible result. The next database test would record the server's transaction outcome and read back the affected rows independently.

## Evidence

[Architecture](../ARCHITECTURE.md), [API contract](../API.md), [testing and browser boundary](../TESTING.md) and [local demo](../LOCAL_DEMO.md). The underlying offline build, LocalDemo HTTP and artifact manifest evidence is retained for private review.
