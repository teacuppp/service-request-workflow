# v0.1.0-portfolio — initial source release

## Included

A single Spring Boot / React service desk application: form login, session/CSRF, requester ownership, ticket creation, details/history and administrator status progression. LocalDemo runs on loopback with synthetic in-memory fixtures and restores its seed on restart. Source, original tests, Maven Wrapper scripts and Apache-2.0 / third-party notices are included; no application JARs, npm dependencies or runtime bundles are distributed.

## Baseline and changes

The input source ZIP SHA-256 is `3dde90eded353879c50e87b5a8ba85b91448ec7302fe9654e9162424634314e6`. Application source, tests, POM, dependency lockfile, Guard and launch scripts are unchanged. Release preparation changes only README / essential acceptance documentation and adds SECURITY.md, these notes and RELEASE_SHA256SUMS.txt. Original SOURCE_SHA256SUMS.txt and RELEASE_BASELINE.json remain records of the frozen input; the new checksum manifest covers the prepared release files except itself. The initial commit establishes new portfolio history without importing or rewriting unrelated development history.

## Historical evidence, not reruns

- Backend: 353 PASS, 4 real-MySQL tests SKIPPED.
- Frontend: 4 offline PASS; TypeScript / Vite build PASS.
- LocalDemo HTTP: 79 actual requests and 66 additional PASS assertions over two startups.
- Safari manual: 21 PASS, USER_ATTESTED_MANUAL, including responsive checks.
- Chrome original automation: 0/30 NOT RUN.

No builds, application tests, services or browsers were run during this release preparation. Content and checksum verification are release checks, not new functional acceptance.

## Explicit limitations

Boot 3.5.16 and its frozen dependency set remain. Spring Security findings are under review; full SCA is incomplete and known Spring / Tomcat / Connector/J findings are not fully remediated. Boot 4 migration Phase 2.8B has not started. Real MySQL 8.4, real TLS handshake and production persistence are not verified for this candidate. No production deployment or security certification is claimed. Run only the local fixture with synthetic data; see [security policy](../SECURITY.md).

## Licensing

Project-specific source: Apache-2.0. Original LICENSE, NOTICE, authorship records, third-party license inventory and Maven Wrapper notices are preserved. Dependency licenses are not replaced by the project license. Binary distribution requires separate redistribution review.
