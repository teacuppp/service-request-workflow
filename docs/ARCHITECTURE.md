# Architecture

## Packaged application

```mermaid
flowchart LR
  Browser["Browser"] -->|"GET pages and assets"| Spring["Spring Boot / Spring MVC"]
  Browser -->|"Relative API requests, session cookie"| Spring
  Spring --> Assets["Vite-built React and CSS in the JAR"]
  Spring --> Security["Spring Security filter chain"]
  Security --> MVC["REST controllers"]
  MVC --> Service["TicketService and category service"]
  Service --> Repo["Spring Data JPA repositories"]
  Repo --> DB["MySQL in the database-backed profile"]
```

Vite builds the frontend before Maven packages the backend. Spring serves the app shell for the dashboard, create page and ticket detail route. Static assets use a separate resource mapping, and API requests still receive their API response status and shape. The single origin simplifies browser cookie handling and keeps the frontend from requiring a separate CORS trust relationship.

## Session authentication

```mermaid
sequenceDiagram
  actor B as Browser
  participant S as Spring Security
  participant U as UserDetailsService
  B->>S: GET /login
  S-->>B: HTML form and CSRF value
  B->>S: POST /login with form token
  S->>U: Load account by username
  U-->>S: Principal data and BCrypt password hash
  S->>S: Verify password, change session ID and save security context
  S-->>B: Redirect and updated JSESSIONID
  B->>S: GET /api/session with cookie
  S-->>B: Actor, role and current CSRF response
```

The server stores the security context in the HTTP session. Rotating the session ID on authentication protects against session fixation. Session cookies accompany same-origin requests. A separate CSRF value is required for mutations because browsers can send cookies automatically. The React client uses the header name and token from the current session response. Login and logout forms carry a hidden token. Verified local cookie flags were HttpOnly and SameSite=Lax over loopback HTTP.

## Authorization

```mermaid
flowchart TD
  Request["Authenticated request"] --> Role{"Principal role"}
  Role -->|"Requester"| Owner["List by createdBy; detail and history by ID and owner"]
  Owner --> Match{"Ticket in owner scope?"}
  Match -->|"Yes"| Read["Return ticket or history"]
  Match -->|"No"| Missing["404"]
  Role -->|"Administrator"| All["List and open all tickets"]
  Role -->|"Requester"| Create["Create with principal as owner"]
  Role -->|"Administrator"| Transition["Change status through the status endpoint"]
```

Security restricts operations by role. The service applies the owner predicate for requester reads, including before fetching history. The 404 response uses the same outcome for absent and foreign tickets, which avoids confirming another user's ticket exists. Administrator privileges concern the application's workflows and are separate from the database account's grants.

## Ticket creation

```mermaid
sequenceDiagram
  actor R as Requester
  participant A as Ticket API
  participant S as TicketService
  participant C as CategoryRepository
  participant T as TicketRepository
  R->>A: POST /api/tickets with session and CSRF
  A->>S: Validated request DTO
  S->>S: Resolve requester and owner from principal
  S->>C: Check category exists
  S->>T: Save New ticket
  A-->>R: 201, ticket and Location
```

The request DTO accepts title, description and category ID. The service trims text before validation. The authenticated actor supplies the owner, and the service creates the ticket in New status.

## Status change and history

```mermaid
sequenceDiagram
  actor A as Administrator
  participant C as TicketController
  participant S as Transactional TicketService
  participant T as TicketRepository
  participant H as StatusHistoryRepository
  A->>C: PATCH status with session and CSRF
  C->>S: Request next state
  S->>T: Find ticket with pessimistic write lock
  alt Illegal next state
    S-->>C: InvalidStatusTransitionException
    C-->>A: 409
  else Legal next state
    S->>T: Update status and flush
    S->>H: Save and flush history with actor and timestamp
    S-->>C: Return through transaction proxy
    C-->>A: 200 on success
  end
```

Allowed edges are New → In Progress and In Progress → Resolved. In the JPA path both writes share the service transaction. The row lock serializes competing changes to one ticket. History records the transition, actor and date so the current state and past decisions can be inspected separately. Day 6 exercised the service behavior with Mockito substitutes.

## Persistence model

```mermaid
erDiagram
  USERS ||--o{ TICKETS : owns
  CATEGORIES ||--o{ TICKETS : groups
  TICKETS ||--o{ STATUS_HISTORY : records
  USERS ||--o{ STATUS_HISTORY : changes
  USERS {
    bigint id PK
    varchar username UK
    varchar password_hash
    varchar role
  }
  CATEGORIES {
    bigint id PK
    varchar name UK
  }
  TICKETS {
    bigint id PK
    bigint created_by FK
    bigint category_id FK
    varchar title
    text description
    varchar status
    datetime created_at
  }
  STATUS_HISTORY {
    bigint id PK
    bigint ticket_id FK
    bigint changed_by FK
    varchar from_status
    varchar to_status
    datetime changed_at
  }
```

These relationships reflect the JPA mappings and the project schema design. Database-backed profiles use Connector/J, a DataSource and a database guard. The local fixture imports selected controllers and services and supplies mock repositories instead. Its demo records are JVM memory. Real MySQL and real TLS handshake acceptance are NOT RUN for this candidate. Production database persistence and observation remain unverified.
