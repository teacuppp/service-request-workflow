# Third-party licenses

This source snapshot contains project code, dependency declarations and Apache Maven Wrapper scripts.
Dependency JARs, npm packages, generated frontend bundles and LocalDemo runtime bundles are excluded.
Project Apache-2.0 terms apply to project-specific code. Each dependency keeps its own terms.

The Wrapper license and full upstream notice are provided in third_party/apache-maven-wrapper-3.3.4/.
No Wrapper JAR is included. The scripts are unchanged from upstream 3.3.4 only-script.

Known license declarations were checked against cached POMs, local package metadata and the lockfile.
REVIEW identifies platform artifacts or standalone notices unavailable locally. Those artifacts are excluded.
A binary release needs a separate redistribution review, including Connector/J GPLv2 with Universal FOSS Exception
and Hibernate LGPL obligations. This inventory does not relicense dependencies.

| Package | Version | License | Dependency use | Bundled in source | Status |
| --- | --- | --- | --- | --- | --- |
| ch.qos.logback:logback-classic | 1.5.34 | EPL-2.0  /  LGPL-2.1-only | transitive or boot tooling | NO | PASS |
| ch.qos.logback:logback-core | 1.5.34 | EPL-2.0  /  LGPL-2.1-only | transitive or boot tooling | NO | PASS |
| com.fasterxml:classmate | 1.7.3 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| com.fasterxml.jackson.core:jackson-annotations | 2.21 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| com.fasterxml.jackson.core:jackson-core | 2.21.4 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| com.fasterxml.jackson.core:jackson-databind | 2.21.4 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| com.fasterxml.jackson.datatype:jackson-datatype-jdk8 | 2.21.4 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| com.fasterxml.jackson.datatype:jackson-datatype-jsr310 | 2.21.4 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| com.fasterxml.jackson.module:jackson-module-parameter-names | 2.21.4 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| com.jayway.jsonpath:json-path | 2.9.0 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| com.mysql:mysql-connector-j | 9.7.0 | The GNU General Public License, v2 with Universal FOSS Exception, v1.0 | direct compile | NO | PASS |
| com.sun.istack:istack-commons-runtime | 4.1.2 | Eclipse Distribution License - v 1.0 | transitive or boot tooling | NO | PASS |
| com.vaadin.external.google:android-json | 0.0.20131108.vaadin1 | Apache License 2.0 | transitive or boot tooling | NO | PASS |
| com.zaxxer:HikariCP | 6.3.3 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| io.micrometer:micrometer-commons | 1.15.12 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| io.micrometer:micrometer-observation | 1.15.12 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| io.smallrye:jandex | 3.2.0 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| jakarta.activation:jakarta.activation-api | 2.1.4 | EDL 1.0 | transitive or boot tooling | NO | PASS |
| jakarta.annotation:jakarta.annotation-api | 2.1.1 | EPL 2.0  /  GPL2 w/ CPE | transitive or boot tooling | NO | PASS |
| jakarta.inject:jakarta.inject-api | 2.0.1 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| jakarta.persistence:jakarta.persistence-api | 3.1.0 | Eclipse Public License v. 2.0  /  Eclipse Distribution License v. 1.0 | transitive or boot tooling | NO | PASS |
| jakarta.transaction:jakarta.transaction-api | 2.0.1 | EPL 2.0  /  GPL2 w/ CPE | transitive or boot tooling | NO | PASS |
| jakarta.validation:jakarta.validation-api | 3.0.2 | Apache License 2.0 | transitive or boot tooling | NO | PASS |
| jakarta.xml.bind:jakarta.xml.bind-api | 4.0.5 | Eclipse Distribution License - v 1.0 | transitive or boot tooling | NO | PASS |
| net.bytebuddy:byte-buddy | 1.17.8 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| net.bytebuddy:byte-buddy-agent | 1.17.8 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| net.minidev:accessors-smart | 2.5.2 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| net.minidev:json-smart | 2.5.2 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.antlr:antlr4-runtime | 4.13.2 | BSD-3-Clause | transitive or boot tooling | NO | PASS |
| org.apache.logging.log4j:log4j-api | 2.24.3 | Apache-2.0 | transitive or boot tooling | NO | PASS |
| org.apache.logging.log4j:log4j-to-slf4j | 2.24.3 | Apache-2.0 | transitive or boot tooling | NO | PASS |
| org.apache.tomcat.embed:tomcat-embed-core | 10.1.55 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.apache.tomcat.embed:tomcat-embed-el | 10.1.55 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.apache.tomcat.embed:tomcat-embed-websocket | 10.1.55 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.apiguardian:apiguardian-api | 1.1.2 | The Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.aspectj:aspectjweaver | 1.9.25.1 | Eclipse Public License - v 2.0 | transitive or boot tooling | NO | PASS |
| org.assertj:assertj-core | 3.27.7 | Apache-2.0 | transitive or boot tooling | NO | PASS |
| org.awaitility:awaitility | 4.2.2 | Apache 2.0 | transitive or boot tooling | NO | PASS |
| org.eclipse.angus:angus-activation | 2.0.3 | EDL 1.0 | transitive or boot tooling | NO | PASS |
| org.glassfish.jaxb:jaxb-core | 4.0.9 | Eclipse Distribution License - v 1.0 | transitive or boot tooling | NO | PASS |
| org.glassfish.jaxb:jaxb-runtime | 4.0.9 | Eclipse Distribution License - v 1.0 | transitive or boot tooling | NO | PASS |
| org.glassfish.jaxb:txw2 | 4.0.9 | Eclipse Distribution License - v 1.0 | transitive or boot tooling | NO | PASS |
| org.hamcrest:hamcrest | 3.0 | BSD-3-Clause | transitive or boot tooling | NO | PASS |
| org.hibernate.common:hibernate-commons-annotations | 7.0.3.Final | Apache License Version 2.0 | transitive or boot tooling | NO | PASS |
| org.hibernate.orm:hibernate-core | 6.6.53.Final | GNU Library General Public License v2.1 or later | transitive or boot tooling | NO | PASS |
| org.hibernate.validator:hibernate-validator | 8.0.3.Final | Apache License 2.0 | transitive or boot tooling | NO | PASS |
| org.jboss.logging:jboss-logging | 3.6.3.Final | Apache License 2.0 | transitive or boot tooling | NO | PASS |
| org.junit.jupiter:junit-jupiter | 5.12.2 | Eclipse Public License v2.0 | transitive or boot tooling | NO | PASS |
| org.junit.jupiter:junit-jupiter-api | 5.12.2 | Eclipse Public License v2.0 | transitive or boot tooling | NO | PASS |
| org.junit.jupiter:junit-jupiter-engine | 5.12.2 | Eclipse Public License v2.0 | transitive or boot tooling | NO | PASS |
| org.junit.jupiter:junit-jupiter-params | 5.12.2 | Eclipse Public License v2.0 | transitive or boot tooling | NO | PASS |
| org.junit.platform:junit-platform-commons | 1.12.2 | Eclipse Public License v2.0 | transitive or boot tooling | NO | PASS |
| org.junit.platform:junit-platform-engine | 1.12.2 | Eclipse Public License v2.0 | transitive or boot tooling | NO | PASS |
| org.mockito:mockito-core | 5.17.0 | MIT | transitive or boot tooling | NO | PASS |
| org.mockito:mockito-junit-jupiter | 5.17.0 | MIT | transitive or boot tooling | NO | PASS |
| org.objenesis:objenesis | 3.3 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.opentest4j:opentest4j | 1.3.0 | The Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.ow2.asm:asm | 9.7.1 | BSD-3-Clause | transitive or boot tooling | NO | PASS |
| org.skyscreamer:jsonassert | 1.5.3 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.slf4j:jul-to-slf4j | 2.0.18 | MIT | transitive or boot tooling | NO | PASS |
| org.slf4j:slf4j-api | 2.0.18 | MIT | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-autoconfigure | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-starter | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-starter-data-jpa | 3.5.16 | Apache License, Version 2.0 | direct compile | NO | PASS |
| org.springframework.boot:spring-boot-starter-jdbc | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-starter-json | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-starter-logging | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-starter-security | 3.5.16 | Apache License, Version 2.0 | direct compile | NO | PASS |
| org.springframework.boot:spring-boot-starter-test | 3.5.16 | Apache License, Version 2.0 | direct test | NO | PASS |
| org.springframework.boot:spring-boot-starter-tomcat | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-starter-validation | 3.5.16 | Apache License, Version 2.0 | direct compile | NO | PASS |
| org.springframework.boot:spring-boot-starter-web | 3.5.16 | Apache License, Version 2.0 | direct compile | NO | PASS |
| org.springframework.boot:spring-boot-test | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-test-autoconfigure | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.data:spring-data-commons | 3.5.13 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.data:spring-data-jpa | 3.5.13 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.security:spring-security-config | 6.5.11 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.security:spring-security-core | 6.5.11 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.security:spring-security-crypto | 6.5.11 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.security:spring-security-test | 6.5.11 | Apache License, Version 2.0 | direct test | NO | PASS |
| org.springframework.security:spring-security-web | 6.5.11 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-aop | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-aspects | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-beans | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-context | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-core | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-expression | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-jcl | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-jdbc | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-orm | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-test | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-tx | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-web | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework:spring-webmvc | 6.2.19 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.xmlunit:xmlunit-core | 2.10.4 | The Apache Software License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.yaml:snakeyaml | 2.4 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| org.springframework.boot:spring-boot-jarmode-tools | 3.5.16 | Apache License, Version 2.0 | transitive or boot tooling | NO | PASS |
| @emnapi/core | 2.0.0-beta.2 | MIT | transitive | NO | REVIEW |
| @emnapi/runtime | 2.0.0-beta.2 | MIT | transitive | NO | REVIEW |
| @emnapi/wasi-threads | 2.2.0 | MIT | transitive | NO | REVIEW |
| @napi-rs/wasm-runtime | 1.2.6 | MIT | transitive | NO | REVIEW |
| @oxc-project/types | 0.156.0 | MIT | transitive | NO | PASS |
| @rolldown/binding-android-arm-eabi | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-android-arm64 | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-darwin-arm64 | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-darwin-x64 | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-freebsd-x64 | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-linux-arm-gnueabihf | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-linux-arm64-gnu | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-linux-arm64-musl | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-linux-ppc64-gnu | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-linux-s390x-gnu | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-linux-x64-gnu | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-linux-x64-musl | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-openharmony-arm64 | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-wasm32-wasi | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-win32-arm64-msvc | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/binding-win32-x64-msvc | 1.2.19 | MIT | transitive | NO | REVIEW |
| @rolldown/pluginutils | 1.1.1 | MIT | transitive | NO | PASS |
| @tybys/wasm-util | 0.10.4 | MIT | transitive | NO | REVIEW |
| @types/node | 24.19.2 | MIT | direct dev | NO | PASS |
| @types/react | 19.3.0 | MIT | direct dev | NO | PASS |
| @types/react-dom | 19.3.0 | MIT | direct dev | NO | PASS |
| csstype | 3.2.3 | MIT | transitive | NO | PASS |
| detect-libc | 2.1.2 | Apache-2.0 | transitive | NO | PASS |
| fdir | 6.5.0 | MIT | transitive | NO | PASS |
| fsevents | 2.3.3 | MIT | transitive | NO | PASS |
| lightningcss | 1.33.0 | MPL-2.0 | transitive | NO | PASS |
| lightningcss-android-arm64 | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-darwin-arm64 | 1.33.0 | MPL-2.0 | transitive | NO | PASS |
| lightningcss-darwin-x64 | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-freebsd-x64 | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-linux-arm-gnueabihf | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-linux-arm64-gnu | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-linux-arm64-musl | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-linux-x64-gnu | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-linux-x64-musl | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-win32-arm64-msvc | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| lightningcss-win32-x64-msvc | 1.33.0 | MPL-2.0 | transitive | NO | REVIEW |
| nanoid | 3.3.20 | MIT | transitive | NO | PASS |
| picocolors | 1.1.1 | ISC | transitive | NO | PASS |
| picomatch | 4.0.7 | MIT | transitive | NO | PASS |
| postcss | 8.5.33 | MIT | transitive | NO | PASS |
| react | 19.3.1 | MIT | direct runtime | NO | PASS |
| react-dom | 19.3.1 | MIT | direct runtime | NO | PASS |
| rolldown | 1.2.19 | MIT | transitive | NO | PASS |
| scheduler | 0.28.0 | MIT | transitive | NO | PASS |
| source-map-js | 1.2.2 | BSD-3-Clause | transitive | NO | PASS |
| tinyglobby | 0.2.17 | MIT | transitive | NO | PASS |
| tslib | 2.9.1 | 0BSD | transitive | NO | REVIEW |
| typescript | 5.9.3 | Apache-2.0 | direct dev | NO | PASS |
| undici-types | 7.24.6 | MIT | transitive | NO | PASS |
| vite | 8.3.8 | MIT | direct dev | NO | PASS |
| Apache Maven Wrapper scripts | 3.3.4 | Apache-2.0 | copied third-party source | YES | PASS |
