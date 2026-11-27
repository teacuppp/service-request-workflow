# Service Request Workflow

**A service desk for internal IT requests.** Requesters raise and track their own tickets. Administrators triage the shared queue, move tickets through **New → In Progress → Resolved**, and review who changed each status and when.

**Java 21 · Spring Boot 3.5.16 · Spring Security · Spring Data JPA / Hibernate · MySQL profiles · React · TypeScript**

- **Access control:** Spring Security manages the session and CSRF protection. The service derives ticket ownership from the signed-in user and scopes list, detail, and history reads on the server.
- **Ticket lifecycle:** The administrator-only status endpoint validates each transition. The JPA path groups the status update and history insert in one transaction.
- **Local walkthrough:** Spring Boot serves the React UI and API on one origin. LocalDemo uses synthetic in-memory data and runs on loopback without a database.

[Run LocalDemo](#build-and-start-localdemo) · [Three-minute demo script](docs/portfolio/THREE_MINUTE_DEMO.md) · [API](docs/API.md) · [Test evidence](docs/TESTING.md) · [Security status](SECURITY.md)

**Portfolio source release · v0.1.0-portfolio.** This is an educational engineering demonstration, not a production deployment or a security-certified product. The frozen Spring Boot **3.5.16** baseline is retained. Dependency security findings remain under review; see [SECURITY.md](SECURITY.md).

## LocalDemo in use

### Requester Dashboard

<img src="docs/screenshots/requester-dashboard.png" width="620" alt="Requester dashboard showing two tickets owned by account 1 and the Create ticket button">

*Requester account #1 sees two tickets, including #103, and can create a ticket from this page.*

### Administrator Workspace

<img src="docs/screenshots/administrator-workspace.png" width="620" alt="Administrator workspace showing all four synthetic tickets before ticket 103 changes status">

*Administrator account #3 sees the shared queue of four tickets. Ticket #103 is still New in this capture.*

### Ticket Detail & Status History

<img src="docs/screenshots/ticket-detail.png" width="620" alt="Ticket 103 in progress with a New to In Progress history entry, its timestamp, and administrator account 3">

*After account #3 starts work, ticket #103 shows the New → In Progress transition and its recorded time.*

*Screenshot source: user-supplied Safari captures from the 20 November 2026 manual LocalDemo walkthrough. The application pixels come from the original captures. The published images are crops of the app area with browser controls and window decorations excluded. The full captures are held privately.*

## Core features

- **Requester dashboard:** list and search loaded tickets belonging to the signed-in user.
- **Ticket creation:** choose a category, provide a title and description, and create a request owned by the authenticated requester.
- **Details and history:** view ticket information and recorded status changes; ownership is enforced on the server.
- **Administrator workspace:** view all tickets and progress **New → In Progress → Resolved**.
- **Authentication:** form login, server-side sessions, CSRF-protected mutations and logout.
- **Single-application packaging:** React assets and JSON APIs are served from the same origin.

## Architecture

```text
Browser / React + TypeScript
           │ same-origin HTTP + session cookie + CSRF
           ▼
Spring Security → MVC Controllers → Transactional Services → JPA Repositories
                                                               │
                                               MySQL (separate setup)

LocalDemo: the same application uses in-memory Mockito repository / transaction
fixtures instead of JDBC or JPA. No database is required for the walkthrough.
```

The database model contains `users`, `categories`, `tickets` and `status_history`. The JPA status-change path takes a pessimistic lock and places the status update and history insert in one transaction. This is an implementation design; the in-memory demo does not prove MySQL locking, rollback or durability. See [architecture](docs/ARCHITECTURE.md) and the [API contract](docs/API.md).

## Technology stack

| Layer | Frozen baseline |
| --- | --- |
| Backend | Java 21; Spring Boot **3.5.16**; Spring MVC; Spring Security; Spring Data JPA / Hibernate |
| Database-capable code | MySQL 8.2.0-oriented guarded profiles; Connector/J; HikariCP |
| Frontend | React 19; TypeScript; Vite; locked npm dependencies |
| Build and checks | Maven 3.9.11; Node.js 24; Python 3; JUnit; Mockito; Node test runner |
| Browser suite | Original Playwright-based suite retained; **0/30 NOT RUN** |

Exact dependency declarations are in [backend/pom.xml](backend/pom.xml) and [frontend/package-lock.json](frontend/package-lock.json). Boot 4 migration (Phase 2.8B) has **not started** and is deferred until after the first portfolio release.

## RBAC and security design

The server derives the actor and owner from the authenticated principal. Requesters cannot obtain another requester's ticket details or history, and only administrators can change status. Missing or out-of-scope ticket reads return the same API outcome. Invalid transitions are rejected by the service.

Spring Security manages the session, changes the session ID at login, and requires a valid CSRF token for state-changing requests. React obtains the current actor and CSRF information from the session API; hiding buttons is not an authorization boundary. The HTTP acceptance harness checked ownership, role restrictions, CSRF, session rotation and logout without publishing cookie or token values.

Database-backed profiles require external credentials, a specific schema/account/server identity, `VERIFY_IDENTITY`, and an independently pinned PKCS12 truststore. They disable automatic schema/seed initialization. These controls and historical tests are not a claim that the frozen dependency set is free of vulnerabilities.

## Build and start LocalDemo

### Start an existing bundle

From the repository root, with JDK 21 and an extracted bundle in `./local-demo-bundle`:

```sh
sh scripts/run-demo.sh ./local-demo-bundle 18086
```

For a bundle stored elsewhere, pass the directory containing `demo-runtime` as the first argument. Open <http://127.0.0.1:18086> when the launcher reports the fixture port.

### Build a bundle from source

Use **JDK 21**, **Node.js 24**, **Maven 3.9.11** and **Python 3**. Run the commands from the repository root. A first build needs access to dependency registries; the lockfile fixes frontend dependencies. If dependencies are already cached, add `--offline` to `npm ci` and `-o` to Maven as described in [LocalDemo instructions](docs/LOCAL_DEMO.md).

```sh
(cd frontend && npm ci && npm run build)
(
  cd backend
  RUN_MYSQL_INTEGRATION=false RUN_D10_MYSQL_INTEGRATION=false RUN_D11_MYSQL_LAB=false \
    mvn -B -ntp -Ppackaged-ui clean verify
)
python3 scripts/package-local-demo.py backend ./local-demo-bundle
sh scripts/run-demo.sh ./local-demo-bundle 18086
```

The bundle output directory must not already exist. If agent attachment is restricted, follow the documented cached Mockito `-javaagent` option in [LocalDemo instructions](docs/LOCAL_DEMO.md). The Maven Wrapper scripts are included as an alternative to provisioned Maven; their first use may download Maven.

Open **http://127.0.0.1:18086** after the launcher prints its fixture port. The application binds to loopback. Do not expose it through a public proxy, tunnel or public interface. The Boot JAR alone is not the LocalDemo entry point: the packaging script adds the test fixture and excludes Connector/J and HikariCP from its runtime.

| Synthetic account | Role | Demo-only password |
| --- | --- | --- |
| `requester-a` | Requester | `local-demo-only` |
| `requester-b` | Requester | `local-demo-only` |
| `administrator` | Administrator | `local-demo-only` |

These intentionally public credentials are only for the isolated fixture. Never reuse them for a real database or a deployed service. Try separate browser profiles: create a ticket as requester A, compare requester B's list, then use the administrator to change its status and inspect history. Stop with Ctrl+C. **All demo records and sessions are in memory; restart restores seed data.**

For a separate database-backed environment, read [database configuration](docs/DATABASE_CONFIGURATION.md). This source release does not provision a server, create accounts, include database dumps or provide an automatic schema migration. External credentials and database acceptance are separate work.

## Historical verification

These results predate this release preparation. **No new build, application test or browser run was executed while preparing this initial commit.**

| Evidence layer | Recorded result |
| --- | --- |
| Backend packaged regression | **353 PASS**, **4 real-MySQL tests SKIPPED** |
| Frontend offline checks | **4 PASS**; TypeScript and Vite build passed |
| LocalDemo HTTP acceptance | **79 actual loopback requests**, **66 additional assertions PASS**, two startups |
| Manual Safari acceptance, 2026-11-20 | **21 PASS**, user-attested; requester isolation, creation, admin transition/history, logout and responsive checks |
| Original Chrome automated business suite | **0/30 NOT RUN**; browser initialization was blocked |
| Real MySQL / real TLS handshake for this release candidate | **NOT RUN / NOT VERIFIED** |
| MySQL 8.4 and production persistence | **NOT VERIFIED** |

Manual Safari observations are **USER_ATTESTED_MANUAL**, not automated Chrome results or fabricated HTTP status evidence. The three images above are page-only crops from the manual Safari walkthrough. The original browser-window captures remain private. See the [test evidence summary](docs/TESTING.md), [known limitations](docs/KNOWN_LIMITATIONS.md), and [portfolio release notes](docs/PORTFOLIO_RELEASE_NOTES.md).

## Security status and limitations

- Spring Security dependency findings remain **under review**. Known version-level Spring, Tomcat and Connector/J findings have not been eliminated by this source publication.
- **Full SCA is incomplete**; no dependency-wide clean bill of health or production-readiness claim is made.
- LocalDemo is an in-memory fixture. It cannot establish durable persistence or real database transaction behavior.
- Chrome remains **0/30 NOT RUN**; Safari manual acceptance does not replace it.
- Real MySQL 8.4, a real TLS handshake and production persistence are **not verified** for this release.
- Phase 2.8B migration has **not started**. Dependency remediation remains planned follow-up work.

Use only synthetic data on loopback. Read [SECURITY.md](SECURITY.md) before trying the project.

## Source provenance, license and attribution

This release starts from a frozen, audited source ZIP with SHA-256:

```text
3dde90eded353879c50e87b5a8ba85b91448ec7302fe9654e9162424634314e6
```

Business source, tests, POM, lockfile, launchers and all license/attribution files are unchanged. The original release preparation updated documentation and added a release-file checksum manifest. `SOURCE_SHA256SUMS.txt` and `RELEASE_BASELINE.json` describe the **original frozen input**, including its pre-release metadata; they are preserved as historical records. [RELEASE_SHA256SUMS.txt](RELEASE_SHA256SUMS.txt) covers the original release snapshot at [v0.1.0-portfolio](https://github.com/teacuppp/service-request-workflow/tree/v0.1.0-portfolio) and excludes itself. The later presentation edits and screenshots are tracked in Git.

Project-specific code is licensed under [Apache-2.0](LICENSE). [Authorship and attribution](AUTHORSHIP_AND_ATTRIBUTION.md) records the owner-confirmed Codex-generated files and retained `com.lowell` namespace. [Third-party license records](THIRD_PARTY_LICENSES.md) remain intact. Maven Wrapper scripts retain their original ASF notices in [third_party](third_party/apache-maven-wrapper-3.3.4/NOTICE.txt). Dependencies retain their own licenses; this is a **source-only** release, not a bundled dependency or binary distribution.
