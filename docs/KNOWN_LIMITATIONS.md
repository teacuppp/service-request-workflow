# Known limitations

- **Frozen framework:** Spring Boot 3.5.16 is retained. Spring Security dependency findings remain under review; known version-level findings also concern Tomcat and Connector/J. Full SCA is incomplete. See [SECURITY.md](../SECURITY.md). This portfolio is not production-ready or security-certified.
- **Migration:** Phase 2.8B dependency/framework migration has not started and is deferred until after the first portfolio release.
- **Chrome automation:** the original 30 business assertions remain **0/30 NOT RUN**. The earlier browser initialization was blocked. User-attested Safari checks do not replace Chrome automation.
- **Manual responsive acceptance:** Phase 2.6B recorded **21 PASS / 0 NOT RUN / 0 FAIL** as USER_ATTESTED_MANUAL, including responsive requester list, detail and administrator checks. Four Safari Responsive Design Mode screenshots support administrator/detail views only; requester list checks have no independent screenshot. The images contain personal browser UI and stay private.
- **Demo persistence:** LocalDemo uses in-memory Mockito fixtures. Restart restores the seed and discards demo records and sessions. It does not verify MySQL locks, commit/rollback or durability.
- **Database:** real MySQL and a real TLS handshake are NOT RUN / NOT VERIFIED for this frozen release candidate. MySQL 8.4 and production persistence remain NOT VERIFIED. Existing guards target MySQL 8.2.0; this release does not migrate or provision a database.
- **Provisioning:** a database-capable source path exists, but automatic schema migrations, production accounts, TLS material and real data are not distributed. Use LocalDemo for the portfolio walkthrough.
- **Production observability:** PFS acceptance remains PENDING_SEPARATE_APPROVAL; synthetic correlation evidence is not production proof.
- **Distribution:** source-only; third-party library binaries and runtime bundles are excluded. Public upload still requires the owner's final confirmation.
