# Database profile configuration

The LocalDemo runs without a database. The main application provides explicit MySQL profiles for separately provisioned, isolated databases. The bootstrap profile never creates a DataSource. Database-backed profiles require independent settings under these prefixes.

| Active Spring profiles | Configuration prefix |
| --- | --- |
| `d12-demo` | `workflow.database.d12-demo` |
| `d12-4-writer` | `workflow.database.d12-4-writer` |
| `mysql,d6-local` | `workflow.database.d6-local` |
| `mysql,d10-local` | `workflow.database.d10-local` |
| `mysql` (opt-in historical persistence checks) | `workflow.database.mysql` |

Set these properties in an external Spring configuration or through Spring Boot environment binding. For example, the JDBC URL for `d12-demo` uses `WORKFLOW_DATABASE_D12DEMO_JDBCURL`. Use individually approved identities and TLS material for each profile.

| Property under the profile prefix | Required value |
| --- | --- |
| `jdbc-url` | `jdbc:mysql://127.0.0.1:<port>/<schema>`, with no URL options |
| `identity.schema` | Expected schema, identical to the URL schema |
| `identity.username` | Exact database account name, excluding root |
| `identity.account-host` | Exact host in the database account definition, without SQL wildcards |
| `identity.server-uuid` | Expected lowercase MySQL server UUID |
| `ssl-mode` | `VERIFY_IDENTITY` |
| `truststore-file` | Canonical absolute path to an external PKCS12 truststore with mode 0600 |
| `truststore-sha256` | Lowercase SHA-256 of the independently verified truststore bytes |
| `truststore-password-file` | Canonical absolute path to an external 0600 password file |
| `password-file` | Canonical absolute path to an external 0600 database password file |

Connector/J validates the certificate chain from the pinned truststore and the loopback IP against the server certificate. Keep the configured files and their parent directories protected for the life of the process. The configured SHA-256 pins the truststore file. Certificate rotation requires an independently verified replacement store and digest.

The application verifies actual account, schema, UUID and TLS status before exposing its pool. D12 Reader and Writer additionally require their own exact grant sets, no active role, and MySQL 8.2.0. Writer also verifies secure transport on the server. Review the account constraints before enabling the historical D10 test profile. It requires an exact account Host. Hibernate DDL, Spring SQL initialization and Flyway/Liquibase are disabled for the guarded database profiles. Provisioning MySQL and running the real integration tests are separate activities.
