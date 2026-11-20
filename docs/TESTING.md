# Testing and acceptance

The offline build results were reproduced in Phase 2.3. The live loopback HTTP results are from the separate Phase 2.2 LocalDemo run. Phase 2.6B manual Safari observations were supplied by the user on 2026-11-20. All are historical evidence; this initial source-release preparation did not rerun builds, tests, services or browsers.

| Area | Check | Result |
| --- | --- | --- |
| Backend | Offline packaged build and regression | **353 passed**, **4 real MySQL tests skipped** |
| Frontend | TypeScript | **PASS** |
| Frontend | Vite production build | **PASS** |
| Frontend | Offline component rendering and API contract | **4 passed** |
| HTTP | Loopback LocalDemo, two starts | **79 requests, 66 additional assertions passed** |
| HTTP | Requester A workflow | **PASS** |
| HTTP | Requester B authorization checks | **PASS** |
| HTTP | Administrator workflow | **PASS** |
| Browser | Original 30 business assertions | **0/30, NOT RUN** |
| Browser | Launch under the existing macOS Seatbelt policy | **BLOCKED** |
| Responsive UI | Desktop Safari manual inspection | **USER_ATTESTED_MANUAL PASS** |
| Responsive UI | Mobile Safari manual inspection | **USER_ATTESTED_MANUAL PASS** |
| Database | Real MySQL and real TLS handshake | **NOT RUN** |
| Database | MySQL 8.4 / production persistence | **NOT VERIFIED** |
| Database | Production PFS acceptance | **PENDING_SEPARATE_APPROVAL** |

The HTTP journeys used the packaged React assets, actual Spring routes and security, and an isolated Mockito fixture. The three sessions verified login, session rotation and reuse, rejected CSRF, ownership, ticket creation, status/history and logout. Ticket writes lived in JVM memory. A second JVM restored the original seed and empty history.

## Manual Safari acceptance

Phase 2.6B is **MANUAL ACCEPTANCE COMPLETE: 21 PASS, 0 NOT RUN, 0 FAIL**. User observations covered requester A/B isolation, ticket creation and detail ownership, administrator visibility and a status/history transition, logout/protected-page denial, and desktop/mobile responsive checks. This is USER_ATTESTED_MANUAL evidence, not fabricated HTTP response codes or automated assertions.

The four supplied screenshots show administrator workspace at 380×902 and 1116×897, and ticket detail at 1116×897 and 370×897. Requester list checks have no independent screenshot. The images retain personal browser UI and are not copied into the public repository. Safari manual completion does not change Chrome **0/30 NOT RUN** or establish real MySQL/TLS/persistence. The earlier HTTP harness remains independent historical evidence for CSRF, session and role checks.

## Browser handoff

The earlier local Chrome attempt reached Vite on loopback. Kernel evidence attributed `forbidden-sandbox-reinit` to a Chromium GPU Helper under the outer macOS Seatbelt policy. Phase 2.2 verified that the same conditions still held and stopped before retrying. The original suite retains Chromium sandboxing.

In an authorized macOS host terminal where Chrome can initialize its renderer sandbox and loopback is available, use the original frontend tree. Install approved frontend dependencies, provide an existing Playwright installation, and build `dist`. The original suite intercepts API requests with Playwright fixtures and uses its own Vite preview on loopback.

```sh
export DAY7_FRONTEND_DIR="$PWD/frontend"
export CHROME_EXECUTABLE="<absolute path to the approved Chrome executable>"
# Set PLAYWRIGHT_MODULE to an absolute path to your approved Playwright installation
# if the module is not resolvable from frontend.
(cd "$DAY7_FRONTEND_DIR" && npm run build)
sh scripts/run-browser-acceptance.sh > browser-acceptance.log 2>&1
```

The helper sets `DEBUG=pw:browser` and runs the original suite with a single Node test worker. Review its exit code and assertion count. Inspect mobile and desktop separately against the loopback demo and capture screenshots only after the pages render successfully.
