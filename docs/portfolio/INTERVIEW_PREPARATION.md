# Interview preparation

1. **Why same-origin packaging?** The React client can use relative URLs and the same browser session. That removes the need for a cross-origin API arrangement in the packaged demo. Spring explicitly serves the frontend routes so refreshing a detail page still works.
2. **How does authentication work?** Spring Security processes the form login and looks up the user's BCrypt-backed account. After successful authentication the server saves the security context in the HTTP session, and the browser carries the session cookie.
3. **Why CSRF?** Browsers send session cookies automatically. The mutation must also carry the current CSRF value. Forms use a hidden field, and React obtains the header name and value from the session API.
4. **Why rotate JSESSIONID?** The anonymous ID may already be known before login. Changing it at authentication prevents that pre-login ID from becoming an authenticated credential. The HTTP test compared the IDs without outputting their values.
5. **How is ownership enforced?** The service supplies the owner ID for new tickets from the authenticated principal. For detail, history and lists, the service queries by the principal's ID when the actor is a requester.
6. **Why 404 for a foreign ticket?** The API returns the same outcome for a missing ticket and one outside the actor's scope. This avoids confirming that another user's ticket exists.
7. **How are transitions validated?** The administrator-only status endpoint calls a transactional service. The database-backed JPA path reads the current row under a pessimistic write lock. The service accepts New → In Progress or In Progress → Resolved. A skipped transition returns 409.
8. **Why store separate history?** The ticket row answers its current status. History preserves each transition, its time and the responsible administrator for later review.
9. **How does mocked transaction testing differ from MySQL?** Mockito can verify service calls and ordering. A real transaction is controlled by the database and can establish lock, commit, rollback and durable readback behavior. The local demo discards all changes on restart.
10. **How would you verify atomicity?** In a separately approved test environment, capture the ticket and history baseline independently. Exercise a success and a controlled failure. Correlate request and physical connection with independent statement and transaction evidence. Verify that success changed both records and failure changed neither, using a separate readback after the transaction. A response code alone is insufficient. This is a proposed validation. The public candidate's real MySQL transaction, TLS handshake, and production persistence are unverified.


## Anchor your claims to the evidence

- **Roles and accounts.** Two application roles, Requester and Administrator. The walkthrough uses two requester accounts to demonstrate ownership and one administrator account to demonstrate the shared queue.
- **What ran.** Historical loopback acceptance used real HTTP through Spring MVC and Spring Security with in-memory Mockito fixtures. It recorded 79 HTTP requests and 66 additional passing assertions. The 21 Safari checks are user-attested. The original automated Chrome suite remains 0/30 NOT RUN.
- **Application support.** Explain how you would triage a signed-out API request, an out-of-scope ticket and an invalid status transition using the documented 401, 404 and 409 outcomes. These are API contract cases, independent of the Safari observations. See [API reference](../API.md).
- **Release limits.** The portfolio baseline retains Spring Boot 3.5.16. Full dependency SCA is incomplete, security findings remain under review, and the Boot 4 migration has not started. See [security status](../../SECURITY.md).

For the on-screen sequence and spoken narration, use the [three-minute demo script](THREE_MINUTE_DEMO.md).
