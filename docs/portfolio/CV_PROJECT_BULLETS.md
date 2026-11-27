# CV project bullets

**Stack** Java 21, Spring Boot, Spring Security, Spring Data JPA, Hibernate, MySQL, React, TypeScript, Vite and Maven.

## English · four bullets

- Built a role-based service desk application with requester ticket creation and administrator status management.
- Packaged a Vite-built React frontend into Spring Boot for same-origin pages, assets and API access.
- Enforced session authentication, CSRF and owner-scoped queries. Designed the JPA status update and history insert to run in one transaction.
- Verified two requester accounts and one administrator account in an isolated LocalDemo. Historical regression results were 353 backend tests passed, four real-MySQL tests skipped and four frontend offline tests passed.

## English · concise three bullets

- Developed a Spring Boot and React service desk with ticket creation, ownership and status history.
- Implemented same-origin packaging, session and CSRF security, and administrator-only state transitions.
- Verified requester isolation and administrator workflows in an in-memory LocalDemo. Historical regression results included 353 passing backend tests and four passing offline frontend tests.

## 中文

- 使用 Spring Boot 和 React 构建内部工单系统，实现请求人创建、归属查询及管理员状态流转。
- 将 Vite 构建产物打包至 Spring Boot。同源会话采用 Spring Security 与 CSRF，状态和历史写入由 JPA 事务服务编排。
- 在回环隔离演示中验证两个请求人账号与一个管理员账号的工作流。历史后端测试 353 项通过、4 项 MySQL 测试跳过，前端离线测试 4 项通过。

## Evidence and claims

Use the [verification summary](../TESTING.md), [architecture](../ARCHITECTURE.md) and [demo walkthrough](../LOCAL_DEMO.md) to substantiate these claims. Four real database integration tests were skipped. Describe the JPA transaction as an implementation design and the historical LocalDemo results as fixture-backed verification. Chrome automation remains 0/30 NOT RUN. Later Safari manual acceptance recorded 21 user-attested PASS results, including responsive checks. Real MySQL and TLS are NOT RUN for this candidate; production persistence is NOT VERIFIED.
