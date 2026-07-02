\# Test Plan — Bond Issuance System (BIS)



\## 1. Objective



This test suite validates the Bond Issuance System against its documented

behavior in `PRODUCT.md`, with a focus on financial correctness: whether the

system creates, allocates, pays, and matures bonds in a way that produces

accurate, spec-compliant monetary outcomes for investors. In a financial

system, a UI bug is an inconvenience; an allocation, coupon, or principal

calculation bug is a direct monetary defect. This suite is weighted

accordingly — the majority of effort went into the subscription, allocation,

coupon, and maturity lifecycle rather than surface-level API contract checks.



\## 2. Scope



\### In scope

\- Bond creation via SFTP file upload, including malformed-file handling and

&#x20; duplicate-filename handling (PRODUCT.md §5)

\- Subscription rules: window enforcement, duplicate-subscription prevention,

&#x20; quantity validation (§6)

\- Proportional allocation math under oversubscription, including the

&#x20; floor-rounding behavior (§7)

\- Daily coupon payment calculation and weekend-skipping (§8)

\- Maturity principal payout and post-maturity coupon cessation (§9)

\- The business-date simulation control endpoints that drive all lifecycle

&#x20; transitions (§12), since the system has no real-time clock and all of the

&#x20; above only happens through `advance-date`



\### Out of scope (and why)

\- \*\*API v1/v2 field-for-field consistency\*\* — not exercised in this pass.

&#x20; Both versions were confirmed reachable via the smoke tests, but a full

&#x20; cross-version diff was deprioritized in favor of deeper coverage of the

&#x20; money-movement logic, given the fixed time budget. Flagged as a coverage

&#x20; gap below.

\- \*\*Concurrency / race conditions on subscription capacity\*\* (§6: "available

&#x20; size must be tracked atomically") — genuinely difficult to test

&#x20; meaningfully without a dedicated load-testing setup, and a single data

&#x20; point from a quick concurrent-request test would be low-confidence either

&#x20; way. Treated as a known gap rather than attempted superficially.

\- \*\*Individual CSV field-validation edge cases\*\* (e.g. ISIN length, currency

&#x20; code validity, faceValue/totalSize upper bounds, couponRate bounds) — the

&#x20; malformed-file test confirms the system correctly rejects malformed input

&#x20; at the file level, but did not enumerate every individual field-validation

&#x20; rule from §5 one-by-one. This is the most likely place for additional bugs

&#x20; if testing continued.

\- \*\*Frontend / UI testing\*\* — the frontend was confirmed reachable and

&#x20; functional in manual exploration (bond marketplace, user switcher) but no

&#x20; automated UI tests were written; this suite is API/SFTP-level only.

\- \*\*Authentication/authorization\*\* — explicitly out of scope per `TASKS.md`.



\## 3. Test Strategy



\### Approach: exploratory-first, then structured

Given the system's behavior wasn't fully known in advance (the spec describes

intended behavior, not verified behavior) and the fixture files were

explicitly marked as "examples only," testing started exploratory: each

scenario was implemented as a single, heavily-logged test that drives the

real system end-to-end via its actual API and SFTP server, printing every

intermediate response. This served two purposes simultaneously: discovering

the true API contract (request/response shapes weren't fully documented in

Swagger beyond endpoint names) and validating business rules in one pass.

Findings were logged immediately to `defects.md` as they were confirmed.



\### Layers tested together, not in isolation

Rather than testing "the subscribe endpoint" or "the allocation engine" as

isolated units, most tests drive a full realistic flow: SFTP upload → API

read-back → date advancement → subscription → allocation → coupon →

maturity. This is closer to integration/end-to-end testing than unit testing,

which is appropriate here since the system's correctness is largely about

how these stages interact through the business-date lifecycle engine, not

about any single endpoint in isolation.



\### Tooling

\- \*\*Java 17 (compiled against; tested with JDK 25 installed locally) + JUnit 5\*\*

&#x20; for test execution and assertions

\- \*\*RestAssured\*\* for HTTP API calls (`/api/v1/...`, `/api/system/...`)

\- \*\*JSch\*\* for direct SFTP file upload, replicating the real bond-issuance

&#x20; ingestion path rather than inserting test data directly into the database

\- \*\*AssertJ\*\* for fluent, readable assertions with descriptive failure

&#x20; messages (`.as("...")`) so failures are self-explanatory without needing to

&#x20; re-read the test body

\- All tests build their own bond fixtures dynamically (unique ISIN per run,

&#x20; dates relative to the live business date read from

&#x20; `GET /api/system/date`) rather than relying on the static fixture CSVs,

&#x20; since the fixtures' fixed dates would quickly fall out of sync with

&#x20; whatever business date the system happens to be at when tests run.



\## 4. Known Trade-offs and Limitations



\- \*\*Shared state across the test run.\*\* The business date and database are

&#x20; global to the running backend and are not reset between tests. This means

&#x20; test order can matter, and any single test's `GET /api/v1/portfolio` or

&#x20; `/api/v1/portfolio/coupons` call returns data across \*all\* bonds an

&#x20; investor has ever touched in the run, not just that test's bond. Every

&#x20; test that reads portfolio/coupon/maturity data filters results by its own

&#x20; `bond\_id` before asserting, to avoid false positives/negatives from this

&#x20; shared state. A more robust setup would call `POST /api/system/reset`

&#x20; and/or use a fresh investor per test, or run against an isolated database

&#x20; per test class; this was not done here due to time constraints, and is the

&#x20; single most important thing to fix before scaling this suite further.

\- \*\*No teardown/cleanup.\*\* Bonds and subscriptions created during testing are

&#x20; not deleted afterward. Given the fixed effort budget and the explicit

&#x20; expectation that the stack is run fresh for evaluation, this was an

&#x20; accepted trade-off rather than building reset/teardown infrastructure.

\- \*\*Exploratory tests, not yet refactored into a clean structured suite.\*\*

&#x20; All tests currently live under `com.bis.tests.exploratory` with verbose

&#x20; console logging left in intentionally, since that logging was essential

&#x20; for confirming actual request/response shapes and is genuinely useful

&#x20; evidence for the defects found. A production-grade follow-up would extract

&#x20; shared setup (bond creation + lifecycle advancement) into reusable helper

&#x20; methods/fixtures and split tests into clearer packages

&#x20; (`bondcreation`, `subscription`, `allocation`, `coupon`, `maturity`).

\- \*\*Single happy-path investor count per scenario.\*\* Most tests use one to

&#x20; three investors; no test exercises all five predefined investors at once

&#x20; or large-N subscription volumes.



tests/

pom.xml

src/test/java/com/bis/tests/

config/

TestConfig.java         - environment config (base URL, SFTP creds, investor IDs)

util/

SftpUploader.java       - JSch-based SFTP upload helper

smoke/

SmokeTest.java          - basic connectivity checks (system date, v1/v2 bonds list)

exploratory/

BondUploadExploratoryTest.java          - valid bond upload -> appears via API

MalformedBondUploadExploratoryTest.java - malformed CSV -> file-level rejection

CouponLifecycleExploratoryTest.java     - full lifecycle, coupon formula accuracy

OversubscriptionExploratoryTest.java    - proportional allocation math (PRODUCT.md §9A)

DuplicateSubscriptionExploratoryTest.java - one-subscription-per-investor rule

SubscriptionWindowExploratoryTest.java  - book window boundary enforcement

InvalidQuantityExploratoryTest.java     - zero/negative/fractional quantity rejection

DuplicateFilenameExploratoryTest.java   - duplicate filename re-upload rejection

CouponWeekendExploratoryTest.java       - weekend coupon skipping

MaturityExploratoryTest.java            - principal payout + post-maturity state



\## 6. Summary of Results



10 scenarios executed. 6 confirmed defects (1 Low, 1 Medium, 3 High,

1 Critical — see `defects.md` for full detail). 4 scenarios confirmed correct

behavior (malformed file rejection, coupon calculation formula accuracy,

subscription window enforcement, maturity payout and post-maturity coupon

cessation). Full case-by-case detail is in `test-cases.md`.



The clearest pattern across findings: \*\*bond creation (SFTP ingestion) and

the date-driven lifecycle engine are comparatively solid\*\*, while the

\*\*subscription endpoint has effectively no input validation\*\* (DEFECT-004)

and the \*\*allocation and coupon calculation engines have real arithmetic

bugs\*\* (DEFECT-002, DEFECT-006) despite getting the core formulas right in

the simple, non-edge cases (confirmed via the coupon-amount and maturity

tests). This suggests the team's testing to date has likely focused on

happy-path flows and the documented worked example, without testing

rounding/boundary conditions or input validation — a reasonable place to

focus remediation effort first.





\## 5. Suite Structure

