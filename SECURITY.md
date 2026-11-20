# Security policy and current status

## Scope

`v0.1.0-portfolio` is an educational source snapshot, not a production deployment, security certification or promise of maintained production support. Run only the isolated LocalDemo on `127.0.0.1` with synthetic data. Do not publish a running instance, add real credentials, or use the shared demo password outside the fixture.

## Frozen dependencies and unresolved findings

The baseline remains Spring Boot **3.5.16**, with its frozen Spring Security, Hibernate, Jackson, Tomcat and Connector/J declarations. Phase 2.8B migration has **not started**. No dependency or DatabaseGuard change was made for publication.

Spring Security findings remain **under review**, and **full software composition analysis (SCA) is incomplete**. The prior targeted audit is not an exhaustive vulnerability scan. Examples of reviewed upstream findings include:

- [Spring Security CVE-2026-59273](https://spring.io/security/cve-2026-59273/): the frozen Security version is within the vendor's affected range; the application's fixed request-matcher design does not establish the exploit's input-binding prerequisite. Actual exploitation has not been demonstrated.
- [Spring Boot CVE-2026-59414](https://spring.io/security/cve-2026-59414/): the frozen Boot version falls within the affected range; the candidate does not configure the specific `EndpointRequest`/`PathRequest` matcher path. This does not remove the need for dependency remediation.
- [Spring Security CVE-2026-59400](https://spring.io/security/cve-2026-59400/): the frozen candidate has no OAuth2 client module or `ClientRegistration`/client secret configuration. Do not infer an existing credential leak from the Security BOM version alone.
- [Apache Tomcat 10 security advisories](https://tomcat.apache.org/security-10.html) and [Oracle's July 2026 CPU](https://www.oracle.com/security-alerts/cpujul2026.html) include version-level findings relevant to the reviewed Tomcat / Connector/J baseline. No full remediation or real-database exploit validation is claimed.

These examples are disclosures, not a complete inventory or a claim that all other dependencies are unaffected. Application reachability and version matching are separate judgments. Keep future dependency assessment and compatibility testing explicit; do not remove security controls to make the demo run.

## Verification boundary

Historical automated checks covered role/ownership enforcement, CSRF, session behavior and service orchestration. LocalDemo uses in-memory Mockito fixtures and resets on restart. It cannot prove database durability or server-side rollback. Real MySQL 8.4, real TLS handshake and production persistence remain **NOT VERIFIED** for this release candidate. Original Chrome automation remains **0/30 NOT RUN**; user-attested Safari manual checks are a separate evidence class.

Database profiles require independently provisioned accounts and TLS material. No credentials, truststore, private key, database dump or automatic production provisioning is distributed. Do not disable `VERIFY_IDENTITY`, broaden grants, or use root as the application identity.

## Reporting a vulnerability

Do not post credentials, session cookies, CSRF tokens, private data or exploit payloads in a public issue. If this repository's GitHub Security tab offers private vulnerability reporting, use that channel. Otherwise, open a non-sensitive issue requesting a private contact method and wait before sending details. No private contact address, response SLA or enabled reporting feature is invented here.

## Distribution

This portfolio release contains source and documentation only. Third-party dependencies keep their own licenses. Any binary redistribution needs its own license/notice review. See [LICENSE](LICENSE), [NOTICE](NOTICE) and [third-party records](THIRD_PARTY_LICENSES.md).
