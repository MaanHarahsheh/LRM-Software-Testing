# LRM integration tests for R16–R20

Run the following command in the **team project root** after the one-time setup.

    mvn -f student4/pom.xml clean verify

Use JDK 17 or 21, Maven 3.9 and a local MySQL 8.4 server. This build uses Java 17 source and target settings. The test-only POM compiles the existing production sources and runs one JUnit 4 suite against a temporary loopback Tomcat server. It uses the existing JSPs, web.xml filters and three servlet mappings. Jetty does not need to be running. Production files and the shared Maven build stay unchanged.

## One-time setup

1. Create a **new, empty, disposable** schema in local MySQL. Do not import init.sql manually.

       CREATE DATABASE lrm_s4_test CHARACTER SET utf8mb4;

2. Use a local database account with schema creation rights for tables, views and indexes within that schema, read/write access, and permission to alter, rename and drop test objects. Use a dedicated local test server. The database URL must use 127.0.0.1 or localhost, an optional port, and exactly /lrm_s4_test without query parameters.
3. Copy student4/test-db.properties.example to database.local.properties in the project root. Fill in the actual local test credentials and port. Keep the file private. If a local file already exists, leave it in place and provide a separate absolute configuration path instead.

       mvn -f student4/pom.xml "-Dlrm.db.config=C:/local/lrm-s4.properties" clean verify

4. The test runner checks the schema name and refuses to start if it contains a table or view. It imports only the table and view definitions from database/init.sql. It makes synthetic accounts with a random password, signs in through the application and uses a separate session per actor. The fixtures are reset between tests. The suite removes the tables and view it created at teardown.
5. If a run is interrupted, check the isolated test schema before retrying. Do not point these tests at any application database. Avoid simultaneous runs against the same test schema.

## Verify the result

- Expect 70 tests, 0 failures, 0 errors and 0 skipped at the end of a successful run. The root command mvn test alone deliberately skips these tests because it does not start the isolated suite.
- Four tests simulate SQL errors. The servlet logs the expected exceptions. R17.11, R18.16 and R19.11 use a temporary CHECK constraint to reject the next history insert and verify rollback. R20.12 temporarily renames the empty-schema fixture's history table, verifies HTTP 503 and restores it. Review JUnit's final result.
- Inspect student4/target/surefire-reports/TEST-s4.Student4SuiteTest.xml and open student4/target/site/jacoco/index.html. The HTML report covers the full production tree under this suite only.
- The available-only status boundary test changes NOW() only in its own database session. Other slots use a date two days after execution. A minute-edge test may briefly wait near a minute or day boundary.
- Use the original team run command for the application demonstration. The test server stops when the suite finishes. This suite does not add accounts or sample data to the running team application.
