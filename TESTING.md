# Running the SE430 tests

Run the four groups below from the repository root in Git Bash. Together they run 196 JUnit cases. A plain `mvn test` cannot supply the different databases and servlet environments. **Do not run it against your application settings.**

## Prerequisites

- JDK 17 or later and Maven 3.9 or later. Both Maven projects target Java 17. Check `mvn -v` before starting. The first build needs access to Maven Central.
- A disposable local MySQL 8 server and the MySQL command-line client. Use a separate instance with no application data. The tests create and change records, triggers and tables.
- Git Bash, including `sed`. VS Code with the Extension Pack for Java is optional. The commands also work in its Git Bash terminal.

## Prepare the four databases

Use a fresh checkout and a **new test-only instance**. Configure a private MySQL client login path called `se430` for this instance. Use a setup account that can create schemas. Replace `PORT` and `ACCOUNT` below with the dedicated server port and setup account. Enter the password at the prompt and check the server identity.

```bash
mysql_config_editor set --login-path=se430 --host=127.0.0.1 --port=PORT --user=ACCOUNT --password
mysql --login-path=se430 -e 'SELECT @@hostname, @@port, @@datadir'
```

Stop if this points to an application server or if any of the four schemas already exists. Create the schemas once, then import only the table definitions, view and department seeds for the first three. Running all of `database/init.sql` would select the application database and execute unrelated SQL.

```bash
mysql --login-path=se430 <<'SQL'
CREATE DATABASE lrm_test CHARACTER SET utf8mb4;
CREATE DATABASE lrm_resource_test CHARACTER SET utf8mb4;
CREATE DATABASE lrm_reservation_test CHARACTER SET utf8mb4;
CREATE DATABASE lrm_s4_test CHARACTER SET utf8mb4;
SQL
```

If creation succeeded, initialize the first three schemas. Leave `lrm_s4_test` empty for Manaf’s suite.

```bash
mkdir -p target
sed -n '/^CREATE TABLE IF NOT EXISTS faculties/,/^-- testing/p' database/init.sql > target/schema.sql
for db in lrm_test lrm_resource_test lrm_reservation_test; do
  mysql --login-path=se430 "$db" < target/schema.sql || break
done
```

Give the test account read and write access only on these disposable schemas. Laith and Omar need trigger privileges. Use a disposable instance with binary logging disabled for these trigger tests. Manaf needs permission to create, alter, rename and drop tables, indexes and views in his schema.

### Private connection files

Set `CFG` in **both terminals** to a directory outside the checkout. This example uses Git Bash on Windows. On Linux or macOS, use `export CFG="$HOME/.se430-test"` instead.

```bash
export CFG="$(cygpath -m "$HOME/.se430-test")"
mkdir -p "$CFG"
```

Create these four files there using the property names from `student4/test-db.properties.example`. Set `db.user` and `db.password` privately. Set `db.url` to the corresponding URL below, replacing `PORT` with the dedicated server’s numeric port. Do not add URL parameters. Keep the files outside Git.

| File | db.url |
|---|---|
| lrm_test.properties | `jdbc:mysql://127.0.0.1:PORT/lrm_test` |
| lrm_resource_test.properties | `jdbc:mysql://127.0.0.1:PORT/lrm_resource_test` |
| lrm_reservation_test.properties | `jdbc:mysql://127.0.0.1:PORT/lrm_reservation_test` |
| lrm_s4_test.properties | `jdbc:mysql://127.0.0.1:PORT/lrm_s4_test` |

## Run one method or class

In the test terminal, the first command runs one logout test and the second runs all five. These optional checks are outside the 196-case total.

```bash
mvn -Dlrm.integration=true "-Dlrm.db.config=$CFG/lrm_test.properties" '-Dtest=UserLogoutTest#logsOutAndBlocksNextRequest' test
mvn -Dlrm.integration=true "-Dlrm.db.config=$CFG/lrm_test.properties" -Dtest=UserLogoutTest test
```

## Start the servlet application for Laith

Only R06–R10 need this separate server. In a second Git Bash terminal, set `CFG` as above. Use a disposable web copy of the committed files to keep the server build separate. Start from the repository root. The temporary descriptor binds Jetty to loopback and disables hot reload. It leaves the project POM unchanged.

```bash
WEB=$(mktemp -d)
git archive HEAD | tar -x -C "$WEB"
cd "$WEB"
sed '/<scan>1<\/scan>/c\                    <scan>0</scan><httpConnector><host>127.0.0.1</host><port>18180</port></httpConnector>' pom.xml > jetty-local.xml
mvn -f jetty-local.xml "-Dlrm.db.config=$CFG/lrm_resource_test.properties" org.eclipse.jetty.ee10:jetty-ee10-maven-plugin:12.1.16:run
```

Wait for Jetty to report `127.0.0.1:18180` and an available `/L.R.M` context. Keep it running for Laith’s group. The application and the tests must use the same fresh resource database.

## Run all 196 cases with JaCoCo

In the **test terminal** at the repository root, define the following once. To run one group, use only its commands below. For the complete project, run all four groups in sequence. Do not enable shell exit-on-error. Maan’s and Omar’s test commands return a failure status. Run the separate report commands even after these failures.

```bash
jac=org.jacoco:jacoco-maven-plugin:0.8.14
common=(-Dlrm.integration=true -Djacoco.append=false)
maan=(-Dtest=UserManagementSuite "-Dlrm.db.config=$CFG/lrm_test.properties")
laith=(-Dtest=CatalogWriteTest,ResourceFactoryTest,ResourceImageTest,ResourceServletTest "-Dlrm.db.config=$CFG/lrm_resource_test.properties" -Dlrm.test.url=http://127.0.0.1:18180/L.R.M)
omar=(-Dtest=ReservationTransactionTest,ReservationAvailabilityTest,ReservationConcurrencyTest,ReservationLifecycleTest,ReservationReadAccessTest "-Dlrm.db.config=$CFG/lrm_reservation_test.properties")
```

### Maan · R01–R05

```bash
mvn "${common[@]}" "${maan[@]}" "$jac:prepare-agent" test
mvn "$jac:report"
cp -R target/site/jacoco target/maan-report
```

### Laith · R06–R10

```bash
mvn "${common[@]}" "${laith[@]}" "$jac:prepare-agent" test
mvn "$jac:report"
cp -R target/site/jacoco target/laith-report
```

### Omar · R11–R15

```bash
mvn "${common[@]}" "${omar[@]}" "$jac:prepare-agent" test
mvn "$jac:report"
cp -R target/site/jacoco target/omar-report
```

### Manaf · R16–R20

```bash
mvn -f student4/pom.xml "-Dlrm.db.config=$CFG/lrm_s4_test.properties" verify
```

Manaf’s Maven module starts its own Tomcat server and initializes its empty schema. Check the final Surefire totals even when the servlet logs an expected database error. Stop Jetty with **Ctrl+C** after Laith’s tests. His fixtures leave records behind, so use a fresh resource schema before repeating his group. Dispose of the dedicated test instance after use.

## Read the results

Open the following files in a browser. For example, in Git Bash on Windows run `explorer.exe "$(cygpath -w target/maan-report/index.html)"`.

| Group | HTML report |
|---|---|
| Maan | `target/maan-report/index.html` |
| Laith | `target/laith-report/index.html` |
| Omar | `target/omar-report/index.html` |
| Manaf | `student4/target/site/jacoco/index.html` |

The first three groups use separate report copies because Maven reuses `target/site/jacoco`. Start with fresh output folders. Check that each test run produced a fresh `jacoco.exec` before reading its report. Open a package, class and source file. Green lines are covered, yellow lines partially covered and red lines missed. Hover over a branch diamond to see missing outcomes.

These reports show the production tree visible to each test JVM. Laith’s HTTP server runs in a separate JVM, so its servlet execution is outside his Maven test agent. The PDF uses assigned scopes and a separately instrumented integrated run. Do not average the four percentages. Surefire XML and text results are in `target/surefire-reports` or `student4/target/surefire-reports`.

## Expected results

| Student | Requirements | Executions | Passed | Failed |
|---|---|---:|---:|---:|
| Maan | R01–R05 | 45 | 44 | 1 |
| Laith | R06–R10 | 19 | 19 | 0 |
| Omar | R11–R15 | 62 | 61 | 1 |
| Manaf | R16–R20 | 70 | 70 | 0 |
| **Combined** | **R01–R20** | **196** | **194** | **2** |

The reference run had zero errors and zero skips. Two active assertions exposed application defects. Investigate any additional failures, errors or skips.

- **R03** — `reportsStaleVersionConflict` confirms the saved profile stays unchanged, but the form shows a department error instead of a version conflict.
- **R13** — `rc06_concurrentApproveOverlapping_onlyOneApproved` expects one approval. Both requests remain pending.
- **Intermittent R13 deadlock** — `rc08_differentResourcesConcurrent_bothSucceed` passed in the reference integrated run. In an earlier separate run a database deadlock rolled back one independent booking.
