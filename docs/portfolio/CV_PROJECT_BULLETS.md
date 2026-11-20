# CV project bullets

**Stack** Java 21, Spring Boot, Spring Security, Spring Data JPA, Hibernate, MySQL, React, TypeScript, Vite and Maven.

## English · four bullets

- Built a role-based service desk application with requester ticket creation and administrator status management.
- Packaged a Vite-built React frontend into Spring Boot for same-origin pages, assets and API access.
- Enforced session authentication, CSRF and owner-scoped queries. Used a transactional JPA service to pair status changes with history.
- Verified three role workflows on an isolated loopback demo and recorded 353 passing backend tests and four passing offline frontend tests.

## English · concise three bullets

- Developed a Spring Boot and React service desk with ticket creation, ownership and status history.
- Implemented same-origin packaging, session and CSRF security, and administrator-only state transitions.
- Verified three role workflows in an isolated demo alongside 353 backend and four offline frontend tests.

## 中文

- 使用 Spring Boot 和 React 构建内部工单系统，实现请求人创建、归属查询及管理员状态流转。
- 将 Vite 构建产物打包至 Spring Boot。同源会话采用 Spring Security 与 CSRF，状态和历史写入由 JPA 事务服务编排。
- 在回环隔离演示中验证三个角色的工作流。后端 353 项及前端 4 项离线测试通过。

## Evidence and claims

Use the [verification summary](../TESTING.md), [architecture](../ARCHITECTURE.md) and [demo walkthrough](../LOCAL_DEMO.md) to substantiate these claims. Four real database tests were skipped. Chrome automation remains 0/30 NOT RUN. Later Safari manual acceptance recorded 21 user-attested PASS results, including responsive checks. Real MySQL and TLS are NOT RUN for this candidate; production persistence is NOT VERIFIED.
