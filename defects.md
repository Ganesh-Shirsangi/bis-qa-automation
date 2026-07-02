\# Defects Log — Bond Issuance System



\---



\## DEFECT-001: couponRate returned in scientific notation, suggesting floating-point representation



\*\*Severity:\*\* Medium

\*\*Spec reference:\*\* PRODUCT.md Section 13 — "All monetary values use exact decimal representation... No floating-point arithmetic for financial calculations." Also Section 5: "couponRate is a daily rate... at most 4 decimal places."



\*\*Steps to reproduce:\*\*

1\. Upload a valid bond CSV via SFTP with `couponRate=0.0005`, e.g.:





2\. Query `GET /api/v1/bonds`



\*\*Expected result:\*\* `coupon\_rate` should be returned as `0.0005` (or as a string, to preserve exact decimal precision).



\*\*Actual result:\*\* `coupon\_rate` is returned as `5.0E-4` (scientific notation, indicating a `float`/`double` JSON serialization rather than `BigDecimal`/string).



\*\*Evidence (actual API response):\*\*

```json

{

&#x20; "id": 1,

&#x20; "isin": "EXPL49467760",

&#x20; "issuer\_name": "Exploratory Corp",

&#x20; "bond\_name": "Explore Test Notes",

&#x20; "currency": "MYR",

&#x20; "face\_value": 1000.0,

&#x20; "coupon\_rate": 5.0E-4,

&#x20; "maturity\_date": "2026-07-20",

&#x20; "total\_size": 100000,

&#x20; "available\_size": 100000,

&#x20; "book\_open\_date": "2026-07-01",

&#x20; "book\_close\_date": "2026-07-05",

&#x20; "status": "PENDING"

}

```



\## DEFECT-002: Proportional allocation rounds instead of flooring, causing total allocated to exceed totalSize



\*\*Severity:\*\* High

\*\*Spec reference:\*\* PRODUCT.md Section 7 — "Each subscriber gets: `floor(their\_quantity / total\_subscribed × totalSize)`"



\*\*Steps to reproduce:\*\*

1\. Upload a bond with `totalSize=100000`.

2\. Subscribe three investors during the book window:

&#x20;  - INV-001: quantity 40000

&#x20;  - INV-002: quantity 30000

&#x20;  - INV-003: quantity 50000

&#x20;  (Total subscribed = 120,000, oversubscribed against totalSize = 100,000)

3\. Advance the business date past `bookCloseDate` to trigger allocation.

4\. Query `GET /api/v1/portfolio` with each investor's `X-User-Id` header and inspect `allocated\_quantity`.



\*\*Expected result (per spec formula, floor division):\*\*

\- INV-001: floor(40000/120000 × 100000) = 33333

\- INV-002: floor(30000/120000 × 100000) = 25000

\- INV-003: floor(50000/120000 × 100000) = 41666

\- Total allocated: 99999 (1 unit intentionally unallocated due to floor rounding)



\*\*Actual result:\*\*

\- INV-001: 33334

\- INV-002: 25000

\- INV-003: 41667

\- Total allocated: 100001



\*\*Evidence:\*\* INV-001 and INV-003 (both with non-integer division results) were rounded up by 1 unit each; INV-002 (an exact integer division result) was unaffected — consistent with the allocation engine using round-half-up instead of floor/truncation.



\*\*Business impact:\*\* Total allocated quantity (100,001) exceeds the bond's actual `totalSize` (100,000). This means the system is promising more principal and coupon payments than the bond was actually issued for — a direct over-allocation of capital that would compound into incorrect coupon payments (Section 8) and incorrect principal returns at maturity (Section 9) for every affected bond. This is a core financial correctness defect, not a display/formatting issue.



\*\*Suggested fix direction:\*\* Allocation calculation should use integer floor division (or `BigDecimal` with `RoundingMode.FLOOR`) rather than standard rounding.



\---





\## DEFECT-003: Duplicate subscription by same investor on same bond is accepted instead of rejected



\*\*Severity:\*\* High

\*\*Spec reference:\*\* PRODUCT.md Section 6 — "Each investor may only subscribe once per bond."



\*\*Steps to reproduce:\*\*

1\. Create a bond and advance the business date so it is OPEN for subscriptions.

2\. As INV-001, POST to `/api/v1/bonds/{id}/subscribe` with `{"quantity": 10000}`.

3\. As INV-001 again, POST to the same endpoint with `{"quantity": 5000}`.

4\. Query `GET /api/v1/portfolio` with `X-User-Id: INV-001`.



\*\*Expected result:\*\* The second subscription request should be rejected (4xx response), and only one subscription record (quantity 10000) should exist for INV-001 on this bond.



\*\*Actual result:\*\* The second subscription request returns HTTP 200 (success). Two separate subscription records are created for the same investor on the same bond:

```json

{ "subscription\_id": 5, "bond\_id": 4, "quantity": 10000, "status": "PENDING" }

{ "subscription\_id": 6, "bond\_id": 4, "quantity": 5000, "status": "PENDING" }

```



\*\*Business impact:\*\* An investor can split a single large order into multiple smaller subscription calls to the same bond. Combined with DEFECT-002 (rounding bug in proportional allocation), this opens a path for an investor to manipulate their effective allocation share during oversubscription, since multiple subscription rows for the same investor could behave differently in the allocation algorithm than one larger row would. Even without that interaction, it's a direct, explicit violation of a stated business rule limiting one subscription per investor per bond.



\*\*Suggested fix direction:\*\* Enforce a uniqueness constraint (investor\_id, bond\_id) at the subscription-creation step, returning 409 Conflict or 400 Bad Request on a duplicate attempt.



\---

\## DEFECT-004: Subscription quantity validation is completely absent — zero, negative, and fractional values are all accepted



\*\*Severity:\*\* Critical

\*\*Spec reference:\*\* PRODUCT.md Section 6 — "quantity must be a positive integer."



\*\*Steps to reproduce:\*\*

1\. Create a bond and advance the business date so it is OPEN.

2\. As INV-001, POST `/api/v1/bonds/{id}/subscribe` with `{"quantity": 0}`.

3\. As INV-002, POST the same endpoint with `{"quantity": -100}`.

4\. As INV-003, POST the same endpoint with `{"quantity": 50.5}`.



\*\*Expected result:\*\* All three requests should be rejected with a 4xx response and no subscription record created.



\*\*Actual result:\*\* All three requests returned HTTP 200 and created subscription records:

```json

{ "id": 8, "bond\_id": 6, "investor\_id": "INV-001", "quantity": 0, "status": "PENDING" }

{ "id": 9, "bond\_id": 6, "investor\_id": "INV-002", "quantity": -100, "status": "PENDING" }

{ "id": 10, "bond\_id": 6, "investor\_id": "INV-003", "quantity": 50, "status": "PENDING" }

```

Note the third case: `50.5` was silently truncated to `50` rather than rejected — meaning even where a value is "close" to valid, the system loses precision instead of validating type.



\*\*Business impact:\*\* This is the most severe finding in this assessment.

\- A zero-quantity subscription pollutes the subscriber list with a meaningless entry and likely produces a `0/0` or division-by-irrelevant-zero edge case in the allocation formula (Section 7) when computing `their\_quantity / total\_subscribed`.

\- A negative quantity is actively dangerous: it would reduce `total\_subscribed` in the allocation formula, distorting every other investor's proportional share in that book, and could plausibly result in a subscriber receiving a negative allocation or being allocated more than the bond's totalSize once combined with the rounding bug in DEFECT-002.

\- Silent truncation of fractional input means the system is accepting and processing data it explicitly says it shouldn't, without any error signal to the client — making this a silent data-integrity issue, the worst kind in a financial system, since it produces no error for anyone to notice.



\*\*Suggested fix direction:\*\* Add request-level validation (e.g. `@Positive` and integer-typed deserialization in the request DTO) on the subscribe endpoint, rejecting with 400 Bad Request before any persistence or allocation logic runs.



\---



\## DEFECT-005: Re-uploading a file under a duplicate filename is reprocessed instead of rejected



\*\*Severity:\*\* Medium

\*\*Spec reference:\*\* PRODUCT.md Section 5 — "Duplicate file names are rejected (not reprocessed)."



\*\*Steps to reproduce:\*\*

1\. Upload a valid bond CSV via SFTP under filename `BONDS\_YYYYMMDD\_NNN.csv` containing bond A (e.g. ISIN `FILA...`).

2\. Confirm bond A appears via `GET /api/v1/bonds`.

3\. Upload a second, different bond CSV (bond B, e.g. ISIN `FILB...`) to the SFTP server using the exact same filename as step 1 (overwriting the file).

4\. Query `GET /api/v1/bonds` again.



\*\*Expected result:\*\* The second upload should be rejected because the filename was already processed; bond B should never be created. Bond A should remain unaffected.



\*\*Actual result:\*\* Bond B was created successfully:

```json

{

&#x20; "id": 8,

&#x20; "isin": "FILB90041390",

&#x20; "issuer\_name": "Second Upload Corp",

&#x20; "bond\_name": "Second Notes",

&#x20; "total\_size": 200000,

&#x20; "status": "PENDING"

}

```

Bond A did remain unaffected (no corruption of the original record), but the duplicate-filename guard described in the spec did not prevent the second file from being processed.



\*\*Business impact:\*\* In a real operational setting, a file accidentally re-dropped onto the SFTP server (e.g. after a retry from an upstream system, or a manual re-upload by an operator) would silently create a duplicate bond issuance rather than being safely no-op'd. This could lead to unintended duplicate bond offerings going live to investors.



\*\*Suggested fix direction:\*\* Track processed filenames (the `issuance\_files` table already has a `file\_name` and `status` column per the Hibernate schema logs) and check for an existing `PROCESSED` record with the same filename before parsing/persisting a new upload, rejecting/no-op'ing if found.



\---













































