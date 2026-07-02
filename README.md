\# Bond Issuance System — QA Automation Submission



This repository contains the test automation suite, findings, and supporting

documentation for the Bond Issuance System (BIS) QA assessment.



\## Contents



| File / Folder | Purpose |

|---|---|

| `docker-compose.yml` | Application stack definition (Postgres, SFTP, backend, frontend) |

| `tests/` | Java/Maven automated test suite (JUnit 5 + RestAssured + JSch) |

| `fixtures/` | Sample bond CSV files provided as part of the assignment |

| `sftp/upload/` | Local mount point mirroring the SFTP server's upload directory |

| `test-plan.md` | Testing strategy, scope, and known trade-offs |

| `test-cases.md` | Individual test cases with scenario, expected outcome, priority, and actual result |

| `defects.md` | Confirmed defects with reproduction steps and evidence |

| `run-tests.sh` | Single entry point to run the full suite and generate a report |

| `ai-prompt.log` | Log of AI prompts used while building this submission |



\## Prerequisites



\- Docker Desktop (with the engine running)

\- A terminal (PowerShell, Git Bash, or WSL on Windows; Terminal on macOS/Linux)

\- Java 17+ JDK (tested with JDK 25 installed; project targets Java 17 source/target compatibility)

\- An IDE for development if you want to inspect/modify tests (Eclipse with

&#x20; the Maven (m2e) plugin was used to build this suite; any IDE with Maven

&#x20; support works)

\- Maven is not required as a separate install if using Eclipse's bundled

&#x20; m2e — see `run-tests.sh` notes below if running purely from the command line



\## Setup — Application Stack



1\. Authenticate to the private container registry (credential provided in

&#x20;  the original `TASKS.md`):

```bash

&#x20;  docker login -u candidate -p <password> interviewmarketnode.azurecr.io

```

2\. From this directory, start the stack:

```bash

&#x20;  docker compose up -d

```

3\. Confirm all four containers are running:

```bash

&#x20;  docker compose ps

```

&#x20;  Expected: `postgres`, `sftp`, `backend`, `frontend` all `Up`.

4\. Verify the backend and frontend are reachable:

&#x20;  - API docs: http://localhost:8080/swagger-ui.html

&#x20;  - Frontend: http://localhost:5173



&#x20;  The backend can take 60-90+ seconds to fully start on first boot,

&#x20;  particularly on machines where the published images run under

&#x20;  architecture emulation (e.g. ARM64 images on an AMD64/Intel host produce

&#x20;  a `platform mismatch` warning during `docker compose up` — this is

&#x20;  expected and does not prevent the stack from running, just slows startup).

&#x20;  If Swagger doesn't load immediately, check `docker compose logs backend`

&#x20;  and wait for `Started BisApplication in ... seconds`.



\## Setup — Test Suite



The test suite lives in `tests/` as a standalone Maven project.



1\. Open `tests/` in your IDE as an existing Maven project (in Eclipse:

&#x20;  File → Import → Maven → Existing Maven Projects → select the `tests`

&#x20;  folder).

2\. Let Maven resolve dependencies (JUnit 5, RestAssured, JSch, Jackson,

&#x20;  AssertJ — all declared in `tests/pom.xml`).

3\. Ensure the application stack (above) is running and reachable at

&#x20;  `localhost:8080` / `localhost:2222` before running any tests — the suite

&#x20;  talks to the real, live stack; it does not mock anything.

4\. Run an individual test: right-click a test class → Run As → JUnit Test.

5\. Run the full suite: see `run-tests.sh`, or right-click the `tests`

&#x20;  project → Run As → JUnit Test to run everything under

&#x20;  `src/test/java`.



\## Architecture Decisions



\- \*\*Tests exercise the real, running system end-to-end\*\* — SFTP upload via

&#x20; JSch, HTTP calls via RestAssured against the live backend — rather than

&#x20; mocking any layer. This was a deliberate choice: the assignment is about

&#x20; validating actual system behavior against the spec, and the fixture files

&#x20; were explicitly noted as "examples only," meaning the true request/response

&#x20; contract needed to be discovered empirically rather than assumed. Several

&#x20; defects (e.g. DEFECT-002, DEFECT-004) would not have been caught by a

&#x20; suite that mocked

