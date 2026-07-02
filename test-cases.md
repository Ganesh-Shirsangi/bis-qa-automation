\# Test Cases — Bond Issuance System (BIS)



Each case maps to an automated test under `tests/src/test/java/com/bis/tests/`.

Result reflects actual observed behavior from running the suite against the

live stack, not assumed/expected-only outcomes.



\---



\## TC-01: Valid bond CSV upload creates a bond visible via API



\*\*Maps to:\*\* `exploratory/BondUploadExploratoryTest.java`

\*\*Priority:\*\* High



\*\*Scenario:\*\* Upload a well-formed bond CSV via SFTP to `/upload/bonds/`,

matching the format and validation rules in PRODUCT.md §5. Poll

`GET /api/v1/bonds` until the bond appears.



\*\*Expected outcome:\*\* The bond appears in the bonds list within a few

seconds, with status `PENDING` (since bookOpenDate is in the future), and all

submitted fields correctly reflected in the response.



\*\*Result:\*\* PASS. Bond appeared within 1 second of upload. Response also

included two undocumented fields (`id`, `available\\\_size`) not listed in

PRODUCT.md §5 — not a defect, but a documentation gap worth flagging to the

team. `coupon\\\_rate` was returned in scientific notation (see TC-02 / DEFECT-001).



\---



\## TC-02: couponRate precision/representation in API responses



\*\*Maps to:\*\* `exploratory/BondUploadExploratoryTest.java` (observation),

confirmed via `exploratory/CouponLifecycleExploratoryTest.java`

\*\*Priority:\*\* Medium



\*\*Scenario:\*\* Inspect the JSON representation of `coupon\\\_rate` and verify

whether the underlying value and calculations remain exact, per PRODUCT.md §13

("exact decimal representation... no floating-point arithmetic").



\*\*Expected outcome:\*\* `coupon\\\_rate` should serialize as a plain decimal

(e.g. `0.0005`), and downstream coupon calculations should show no rounding

drift.



\*\*Result:\*\* FAIL (cosmetic/representation) / PASS (actual calculated values).

`coupon\\\_rate` serializes as `5.0E-4` (scientific notation), indicating

internal `double`/`float` use rather than `BigDecimal`. However, the actual

coupon amount calculated and paid (`16666.5`) exactly matched the spec's

worked example. Logged as DEFECT-001 (Low severity) — a real risk for future

precision issues at scale, not a proven calculation error today.



\---



\## TC-03: Malformed CSV produces a file-level rejection, not partial processing



\*\*Maps to:\*\* `exploratory/MalformedBondUploadExploratoryTest.java`

\*\*Priority:\*\* High



\*\*Scenario:\*\* Upload a CSV with an incomplete header row (missing

`maturityDate`, `totalSize`, `bookOpenDate`, `bookCloseDate`) and a data row

with a non-numeric `faceValue` and a mismatched field count.



\*\*Expected outcome:\*\* Per PRODUCT.md §5 ("malformed rows produce file-level

exceptions, not silently skipped"), zero bonds should be created from this

file — including any row that might otherwise look superficially valid.



\*\*Result:\*\* PASS. Neither ISIN in the malformed file resulted in a created

bond. Backend logs confirmed exactly one `issuance\\\_files` insert (status

tracking the failed file) with no corresponding `bonds` insert.



\---



\## TC-04: Full lifecycle produces a mathematically correct daily coupon payment



\*\*Maps to:\*\* `exploratory/CouponLifecycleExploratoryTest.java`

\*\*Priority:\*\* Critical



\*\*Scenario:\*\* Create a bond, fully subscribe it with one investor (no

oversubscription), advance the business date through allocation, and check

the actual coupon payment amount against PRODUCT.md's formula

(`faceValue × couponRate × allocatedQuantity`).



\*\*Expected outcome:\*\* Coupon payment amount should equal `1000 × 0.0005 ×

33333 = 16666.50`, status `PAID`.



\*\*Result:\*\* PASS. Actual payment amount: `16666.5` (numerically equal to

16666.50). Formula correctness confirmed.



\---



\## TC-05: Oversubscription produces correct proportional floor allocation



\*\*Maps to:\*\* `exploratory/OversubscriptionExploratoryTest.java`

\*\*Priority:\*\* Critical



\*\*Scenario:\*\* Recreate PRODUCT.md §9A's worked example: three investors

subscribe 40,000 / 30,000 / 50,000 against a `totalSize` of 100,000

(oversubscribed). Verify each investor's allocated quantity uses floor

division and that the total allocated does not exceed `totalSize`.



\*\*Expected outcome:\*\* Allocations of 33,333 / 25,000 / 41,666, totaling

99,999 (1 unit short of totalSize due to floor rounding, as documented).



\*\*Result:\*\* FAIL. Actual allocations were 33,334 / 25,000 / 41,667, totaling

100,001 — exceeding the bond's actual `totalSize`. Logged as DEFECT-002

(High severity): allocation engine appears to round-half-up instead of

floor, causing real over-allocation of bond principal.



\---



\## TC-06: Duplicate subscription by the same investor is rejected



\*\*Maps to:\*\* `exploratory/DuplicateSubscriptionExploratoryTest.java`

\*\*Priority:\*\* High



\*\*Scenario:\*\* As INV-001, subscribe to a bond, then submit a second

subscription request to the same bond as the same investor with a different

quantity.



\*\*Expected outcome:\*\* Per PRODUCT.md §6 ("each investor may only subscribe

once per bond"), the second request should be rejected (4xx) and only the

first subscription should persist.



\*\*Result:\*\* FAIL. The second request returned HTTP 200 and created a second,

independent subscription record for the same investor/bond pair. Logged as

DEFECT-003 (High severity).



\---



\## TC-07: Subscriptions outside the book window are rejected; within window succeeds



\*\*Maps to:\*\* `exploratory/SubscriptionWindowExploratoryTest.java`

\*\*Priority:\*\* High



\*\*Scenario:\*\* Attempt to subscribe one business day before `bookOpenDate`

(bond still PENDING), then within the window (bond OPEN), then one business

day after `bookCloseDate` (bond CLOSED/ALLOCATED).



\*\*Expected outcome:\*\* Before-open and after-close attempts rejected (4xx);

within-window attempt succeeds (2xx).



\*\*Result:\*\* PASS on all three. Clean, correctly-bounded rejection with a

readable error message (`"Bond is not open for subscription"`).



\---



\## TC-08: Invalid subscription quantities (zero, negative, fractional) are rejected



\*\*Maps to:\*\* `exploratory/InvalidQuantityExploratoryTest.java`

\*\*Priority:\*\* Critical



\*\*Scenario:\*\* Submit subscription requests with `quantity: 0`,

`quantity: -100`, and `quantity: 50.5` from three different investors on the

same OPEN bond.



\*\*Expected outcome:\*\* Per PRODUCT.md §6 ("quantity must be a positive

integer"), all three should be rejected (4xx) with no subscription records

created.



\*\*Result:\*\* FAIL — all three. All three requests returned HTTP 200 and

created subscription records, including a negative quantity (`-100`) and a

silently-truncated fractional quantity (`50.5` → stored as `50`). Logged as

DEFECT-004 (Critical severity) — the most severe finding in this assessment,

given the absence of any input validation on a financial input field.



\---



\## TC-09: Re-uploading a file under a duplicate filename is not reprocessed



\*\*Maps to:\*\* `exploratory/DuplicateFilenameExploratoryTest.java`

\*\*Priority:\*\* Medium



\*\*Scenario:\*\* Upload a valid bond CSV under a fixed filename, confirm it

processes successfully, then upload a second, different bond's CSV content

under the exact same filename (overwriting the file on the SFTP server).



\*\*Expected outcome:\*\* Per PRODUCT.md §5 ("duplicate file names are rejected,

not reprocessed"), the second upload should not create a new bond; the first

bond should remain unaffected.



\*\*Result:\*\* FAIL. The second upload was fully reprocessed and created a new

bond. The first bond did remain unaffected (no corruption), but the

duplicate-filename guard did not prevent reprocessing. Logged as DEFECT-005

(Medium severity).



\---



\## TC-10: No coupon payments occur on Saturday or Sunday



\*\*Maps to:\*\* `exploratory/CouponWeekendExploratoryTest.java`

\*\*Priority:\*\* High



\*\*Scenario:\*\* Allocate a bond to a single investor, then advance the

business date across a calendar range that includes at least one Saturday

and Sunday while the bond remains ALLOCATED. Filter coupon history to this

bond only (database is shared across the test run) and check for any

weekend-dated payments.



\*\*Expected outcome:\*\* Per PRODUCT.md §8 ("no coupon is paid on weekends"),

no coupon payment record should exist with a Saturday or Sunday

`payment\\\_date`; the same daily amount should resume on the next business day.



\*\*Result:\*\* FAIL. Coupon payments existed for every consecutive calendar

day in the range, including both the Saturday and Sunday, each at the full

daily amount. Logged as DEFECT-006 (High severity) — a direct overpayment

defect with real monetary cost.



\---



\## TC-11: Maturity payout returns correct principal and stops further coupon payments



\*\*Maps to:\*\* `exploratory/MaturityExploratoryTest.java`

\*\*Priority:\*\* Critical



\*\*Scenario:\*\* Allocate a bond to a single investor, advance the business

date through and past its `maturityDate`, and verify: bond status becomes

`MATURED`, principal payout equals `faceValue × allocatedQuantity`, and no

coupon payments exist with a `payment\\\_date` after the maturity date.



\*\*Expected outcome:\*\* Bond status `MATURED`; principal payout exactly

`1000.00 × 5000 = 5,000,000.00`, status `PAID`; zero coupon payments dated

after maturity.



\*\*Result:\*\* PASS on all three checks. Principal payout exact, bond status

correct, no post-maturity coupon leakage.



\---



\## Coverage Summary



| Priority | Total | Pass | Fail |

|----------|-------|------|------|

| Critical | 3     | 2    | 1    |

| High     | 5     | 2    | 3    |

| Medium   | 2     | 0    | 2    |

| \*\*Total\*\*| 10    | 4    | 6    |



(TC-02 is counted as a partial/cosmetic fail in the table above; see its

entry for nuance — the calculated value was correct, only the representation

was non-compliant.)

