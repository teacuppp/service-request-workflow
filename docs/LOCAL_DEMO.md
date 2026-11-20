# Local demo

## Start the bundled demo

Use JDK 21 and either build your own bundle below or use the separately supplied, verified Day 6 demo bundle. The bundle directory contains `demo-runtime/classes` and `demo-runtime/lib`. The database-capable Boot JAR alone does not contain the fixture entry point.

From this portfolio directory, set `DAY6_BUNDLE_DIR` to the directory containing `demo-runtime`, then run:

```sh
sh scripts/run-demo.sh "$DAY6_BUNDLE_DIR" 18086
```

The helper uses `JAVA_HOME/bin/java` or `java` on PATH. It starts the fixture entry point with a private temporary directory. When `DAY6_FIXTURE_PORT=18086` appears, open `http://127.0.0.1:18086`. The optional port `0` lets the OS choose the port. The fixture binds only to `127.0.0.1`.

| Account | Role |
| --- | --- |
| `requester-a` | Requester |
| `requester-b` | Requester |
| `administrator` | Administrator |

The shared synthetic password is `local-demo-only`. These accounts are defined only for the local demo. Use separate browser contexts to compare roles. Start as requester A, create a ticket and open its details. As requester B, compare the list and try loading A's ticket. As administrator, open the new request and move it through both legal states.

Stop with Ctrl+C. The records live in JVM memory behind Mockito substitutes. A new JVM starts with the seed tickets and empty status history. The isolated runtime excludes Connector/J and HikariCP, and the fixture disables JDBC/JPA auto-configuration. No external database or persistence service is required.

## Build from source

Use Node 24, Java 21 and Maven 3.9.11 or the project's provisioned Maven Wrapper. With the locked frontend dependencies and Maven artifacts available through an approved cache, build the frontend and then the jar:

```sh
(cd frontend && npm ci --offline && npm run build)
(
  cd backend
  RUN_MYSQL_INTEGRATION=false RUN_D10_MYSQL_INTEGRATION=false RUN_D11_MYSQL_LAB=false \
    mvn -o -B -ntp -Ppackaged-ui clean verify
)
```

For environments that disallow Java agent self-attachment, pass the cached Mockito artifact as a startup agent to Maven Surefire, for example `-DargLine="-javaagent:$MAVEN_CACHE/org/mockito/mockito-core/5.17.0/mockito-core-5.17.0.jar"` after setting `MAVEN_CACHE` to the existing local repository.

To assemble the isolated fixture from this build, use Python 3 and a new output directory. The script checks the packaged UI and clones the exact application class files and required dependencies. It excludes Connector/J and HikariCP.

```sh
python3 scripts/package-local-demo.py backend ./local-demo-bundle
sh scripts/run-demo.sh ./local-demo-bundle 18086
```

The four real MySQL tests remain opt-in. Only the LocalDemo launcher is needed for the demonstration. See [database configuration](DATABASE_CONFIGURATION.md) for the independent database-backed profiles.

LocalDemo acceptance covered 79 actual loopback HTTP requests and 66 additional assertions, including the seed reset across two JVM starts. The browser helper takes the source, browser and Playwright locations from the operator. See [Testing](TESTING.md) for runtime evidence and outstanding browser checks.
