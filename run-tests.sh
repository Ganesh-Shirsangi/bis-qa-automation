#!/bin/bash

# ============================================================
# run-tests.sh - BIS QA Automation Test Suite Entry Point
# Assumes: docker compose up -d is already running and healthy
# ============================================================

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TESTS_DIR="$SCRIPT_DIR/tests"
REPORT_PATH="$TESTS_DIR/target/site/surefire-report.html"

echo "============================================================"
echo " Bond Issuance System - QA Automation Test Suite"
echo "============================================================"
echo ""

echo "Checking backend connectivity..."
curl -sf http://localhost:8080/api/system/date > /dev/null
if [ $? -ne 0 ]; then
    echo "ERROR: Backend not reachable at http://localhost:8080"
    echo "Please run: docker compose up -d and wait ~90 seconds"
    exit 1
fi
echo "Backend reachable. Starting test execution."
echo ""

cd "$TESTS_DIR"

echo "Running full test suite..."
mvn test --no-transfer-progress 2>&1
TEST_EXIT_CODE=$?

echo ""
echo "Generating HTML report..."
mvn surefire-report:report -DskipTests --no-transfer-progress -q

echo ""
echo "============================================================"
echo " Results Summary"
echo "============================================================"

SUREFIRE_DIR="$TESTS_DIR/target/surefire-reports"
TOTAL=0; FAILED=0; ERRORS=0; SKIPPED=0

for xml in "$SUREFIRE_DIR"/*.xml; do
    [ -f "$xml" ] || continue
    t=$(grep -oP 'tests="\K[0-9]+' "$xml" | head -1)
    f=$(grep -oP 'failures="\K[0-9]+' "$xml" | head -1)
    e=$(grep -oP 'errors="\K[0-9]+' "$xml" | head -1)
    s=$(grep -oP 'skipped="\K[0-9]+' "$xml" | head -1)
    TOTAL=$((TOTAL + ${t:-0}))
    FAILED=$((FAILED + ${f:-0}))
    ERRORS=$((ERRORS + ${e:-0}))
    SKIPPED=$((SKIPPED + ${s:-0}))
done

PASSED=$((TOTAL - FAILED - ERRORS - SKIPPED))

echo " Total:   $TOTAL"
echo " Passed:  $PASSED"
echo " Failed:  $FAILED (known defects - see defects.md)"
echo " Errors:  $ERRORS"
echo " Skipped: $SKIPPED"
echo ""
echo " Full HTML report: $REPORT_PATH"
echo "============================================================"

exit $TEST_EXIT_CODE