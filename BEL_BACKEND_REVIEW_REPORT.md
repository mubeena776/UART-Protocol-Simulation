# Bharat Electronics Limited (BEL) — Final Backend Hardening and Mentor Feedback Verification Report

**Project**: UART Communication Protocol Simulation and Testing Framework  
**Organization**: Bharat Electronics Limited (BEL)  
**Technology Stack**: Java 17, Maven, jSerialComm 2.11.0, SQLite JDBC 3.46.1.0, JUnit 5.11.0  
**Verification Date**: 2026-11-23  
**Final Status**: **VERIFIED**

---

## Executive Summary

A controlled backend enhancement and reliability audit was conducted on the existing baseline implementation of the UART Communication Protocol Simulation and Testing Framework. All mentor requirements and engineering hardening criteria were satisfied without breaking changes to existing templates, commands, or database compatibility.

Key achievements:
1. Introduced `BaseVerifier` abstract parent class with invariant checking and reusable protocol helpers while preserving backwards compatibility with existing `Verifier` implementations.
2. Implemented `UartByteReceiver` and `UartTimeoutException` providing byte-by-byte timeout enforcement (`byteTimeoutMs`) alongside overall deadlines (`timeoutMs`) while preserving partial bytes on timeout.
3. Added consistent `(TC-01)`, `(TC-02)` test-case numbering to all logs, SQLite records (`test_case_id` column with safe additive migration), and CSV exports.
4. Removed all payload truncation (32-byte in logs and 4,096-byte in SQLite), providing full byte trace fidelity with buffered UTF-8 stream writing.
5. Implemented a built-in read-only `sql` CLI command supporting ASCII table formatting while strictly enforcing rejection of write/DDL statements and multi-statement injection.
6. Expanded the automated test suite from 60 baseline tests to **87 passing tests** with 0 failures, 0 errors, and 0 skipped tests.

---

## Phase-by-Phase Review and Evidence

### Phase 0 — Baseline Audit & Integrity Check
- **Requirement**: Inspect repository baseline (`pom.xml`, source code, templates, baseline tests, git status). Ensure working baseline and record commit.
- **Existing Implementation**: Clean git repository at commit `8bbb94adcf0b84b5e06315eff0e1368b307034b7`. 60 tests passing out of 60.
- **Change Made**: Audited all 18 source files and 18 test files. Verified Java version (23 runtime targeting Java 17 bytecode) and Maven 3.9.15. Executed baseline test suite.
- **Files Affected**: Read-only inspection of repository.
- **Test Performed**: `git status; git log -n 3; java -version; mvn -version; mvn clean test; mvn clean package`.
- **Result**: Baseline clean; 60 tests passed in 11.55s. Packaged shaded executable JAR.
- **Supporting Evidence**:
  - Commit: `8bbb94adcf0b84b5e06315eff0e1368b307034b7`
  - Tests: `Tests run: 60, Failures: 0, Errors: 0, Skipped: 0`
- **Status**: **VERIFIED**

---

### Phase 1 — Custom Verifier Architecture
- **Requirement**: Introduce an abstract parent class (`BaseVerifier`) that developers can inherit to implement custom verification rules. Enforce null invariants, provide reusable helpers, preserve backwards compatibility with `Verifier` implementations, enforce clear reflection error diagnostics, and demonstrate external compilation/execution.
- **Existing Implementation**: Single `Verifier` interface; `NibbleSwapVerifier`, `ExactMatchVerifier`, and `SampleCustomVerifier` implemented `Verifier` directly.
- **Change Made**:
  1. Created `BaseVerifier.java` implementing `Verifier` with `public final boolean verify(byte[], byte[], byte[])` template method that checks for null inputs and delegates to `protected abstract boolean verifyPayload(...)`.
  2. Added protocol helper methods: `requireNonNull`, `requireSameLength`, `requireMinLength`, `byteAtEquals`, `hasHeader`, `hasTail`, `matchRange`, `exactMatch`.
  3. Migrated `NibbleSwapVerifier` and `ExactMatchVerifier` to extend `BaseVerifier`.
  4. Preserved `SampleCustomVerifier` implementing `Verifier` directly.
  5. Enhanced `TestRunner.verifierFor` reflection loading to detect and reject: non-existent classes, non-Verifier classes, abstract classes (`Modifier.isAbstract`), and missing public no-arg constructors.
  6. Added error handling for throwing custom verifiers to log `ERROR` and exit with code 2.
- **Files Affected**:
  - `src/main/java/com/bel/uarttester/BaseVerifier.java` (New)
  - `src/main/java/com/bel/uarttester/NibbleSwapVerifier.java`
  - `src/main/java/com/bel/uarttester/ExactMatchVerifier.java`
  - `src/main/java/com/bel/uarttester/TestRunner.java`
  - `src/test/java/com/bel/uarttester/BaseVerifierTest.java` (New)
- **Test Performed**:
  - Unit tests in `BaseVerifierTest`: null rejection, helper methods, reflection loading, abstract class rejection, missing no-arg constructor rejection, and exception propagation.
  - External compilation test: compiled `ExternalHeaderVerifier` outside the JAR into `target/verify-sandbox/custom-classes` and executed via `-cp` with `java -cp "target/...jar;target/verify-sandbox/custom-classes" com.bel.uarttester.Main ...`.
- **Result**: All tests pass. External verifier executed successfully with exit code 0.
- **Supporting Evidence**:
  - `BaseVerifierTest`: 9/9 tests pass.
  - External verifier CLI output: `External verifier exit code: 0`.
- **Status**: **VERIFIED**

---

### Phase 2 — Dedicated UART Byte Receiver and Timeout Handling
- **Requirement**: Separate receiver component obtaining bytes individually from `UartPort`, enforcing configurable per-byte timeout (`byteTimeoutMs`) and overall response deadline (`timeoutMs`), throwing a descriptive `UartTimeoutException` containing partial bytes.
- **Existing Implementation**: `TestRunner` invoked `port.read(readWireSize, t.timeoutMs)` directly in a single call.
- **Change Made**:
  1. Created `UartTimeoutException.java` extending `IOException` capturing `awaitedIndex`, `expectedBytes`, `receivedCount`, `byteTimeoutMs`, `overallTimeoutMs`, and `partialBytes`.
  2. Created `UartByteReceiver.java` that reads single bytes iteratively, checking thread interruption, calculating remaining overall deadline, applying per-byte timeout, and throwing `UartTimeoutException` with partial bytes on timeout.
  3. Added optional `byteTimeoutMs` property to `Template.java`, safely defaulting to `timeoutMs` to preserve existing template behavior.
  4. Integrated `UartByteReceiver` into `TestRunner.run(...)` with failure diagnostic preservation (`timeout: no reply within X ms` vs `short reply: K of N bytes`).
- **Files Affected**:
  - `src/main/java/com/bel/uarttester/UartTimeoutException.java` (New)
  - `src/main/java/com/bel/uarttester/UartByteReceiver.java` (New)
  - `src/main/java/com/bel/uarttester/Template.java`
  - `src/main/java/com/bel/uarttester/TestRunner.java`
  - `src/test/java/com/bel/uarttester/UartByteReceiverTest.java` (New)
- **Test Performed**:
  - `UartByteReceiverTest`: immediate reply, delayed reply within timeout, first-byte timeout, middle-byte timeout with partial byte retention, overall deadline exceeded, thread interruption, zero-byte read.
  - `FailureDiagnosticsTest`: timeout diagnostic string validation and short-reply byte count diagnostics.
- **Result**: All 7 receiver tests pass. Timeout and short reply diagnostics verified.
- **Supporting Evidence**:
  - `UartByteReceiverTest`: 7/7 tests pass.
  - `FailureDiagnosticsTest`: 4/4 tests pass.
- **Status**: **VERIFIED**

---

### Phase 3 — Preserve Array Numbering and Add Test Case Identifiers
- **Requirement**: Preserve array numbering (`Array 1/3`) and append zero-padded test case IDs `(TC-01)`, `(TC-02)` to all log lines (`SEND`, `RECEIVE`, `RESULT`, `WARN`, `ERROR`), SQLite database rows (`test_case_id` column with safe additive migration), and CSV exports.
- **Existing Implementation**: Logs displayed `Array 1/3` without `(TC-XX)`. SQLite and CSV did not contain `test_case_id`.
- **Change Made**:
  1. In `TestRunner.java`, generated `String tcId = String.format("TC-%02d", arrayNo)` and included `(TC-XX)` in all `SEND`, `RECEIVE`, and `RESULT` log entries.
  2. Updated `ResultStore.java` to include `test_case_id TEXT DEFAULT ''` in table creation and executed safe non-destructive migration (`ALTER TABLE results ADD COLUMN test_case_id TEXT DEFAULT ''`).
  3. Added `test_case_id` to `ResultStore.save` and `ResultStore.printLastResults`.
  4. Updated `CsvExporter.java` to export `test_case_id` in position 6.
- **Files Affected**:
  - `src/main/java/com/bel/uarttester/TestRunner.java`
  - `src/main/java/com/bel/uarttester/ResultStore.java`
  - `src/main/java/com/bel/uarttester/CsvExporter.java`
  - `src/test/java/com/bel/uarttester/ResultStoreTest.java`
  - `src/test/java/com/bel/uarttester/ResultStoreAndExportTest.java`
- **Test Performed**: Multi-array runs in `TestRunnerTest`, `ResultStoreTest`, and CLI multi-array verification.
- **Result**: Logs, SQLite tables, and CSV exports consistently feature `(TC-01)`, `(TC-02)`, etc.
- **Supporting Evidence**:
  - Log output: `2026-11-23 19:05:26.479 | TESTER | SEND | 01 02 03 04 | Array 1/3 (TC-01)`
  - SQLite table schema verified via `PRAGMA table_info(results)`.
  - CSV output: `1,20261123_190507_7168,2026-11-23T19:05:07.883422,external-test,1,TC-01,0A 1B 2C 3D,...`
- **Status**: **VERIFIED**

---

### Phase 4 — Complete Logging Without Payload Truncation
- **Requirement**: Remove 32-byte payload truncation cap from `TestLog.java`. Ensure full hex bytes are logged for all array exchanges. Migrate from silent `PrintWriter` to UTF-8 `BufferedWriter` with immediate flush and explicit exception propagation. Update documentation.
- **Existing Implementation**: `TestLog` called `Template.toHex(bytes, 32)` which truncated payloads exceeding 32 bytes with ` ... (N bytes)`. Internal file writer used `PrintWriter` which swallowed I/O errors.
- **Change Made**:
  1. Updated `TestLog.java` to call `Template.toHex(bytes)` (untruncated).
  2. Migrated internal stream writer to `BufferedWriter` wrapped over `OutputStreamWriter` with UTF-8 encoding.
  3. Added synchronized `writeLine` with `file.flush()` and explicit `RuntimeException` propagation on I/O error.
  4. Updated `README.md` to remove claims of 32-byte / 5.5 KB truncation.
- **Files Affected**:
  - `src/main/java/com/bel/uarttester/TestLog.java`
  - `src/test/java/com/bel/uarttester/TestLogTest.java`
  - `README.md`
- **Test Performed**: Tested with 32-byte, 35-byte, 1,024-byte, and 1 MB payloads in `TestLogTest` and `LargeInputTest`.
- **Result**: Payloads of any size are logged completely without `...` truncation.
- **Supporting Evidence**: `TestLogTest.logsFullHexPayloadWithoutTruncation` passes; 35th byte (`20 21 22`) verified in log file.
- **Status**: **VERIFIED**

---

### Phase 5 — SQLite Primary Keys, Complete Storage, SQL Querying
- **Requirement**: Confirm `id INTEGER PRIMARY KEY AUTOINCREMENT`, preserve `run_id`, remove 4,096-byte hex truncation cap in `ResultStore.java`, enforce safe additive migration, surface uncommitted write exceptions, and implement a built-in read-only `sql` CLI command with ASCII table rendering.
- **Existing Implementation**: `ResultStore` capped payloads at 4,096 bytes with `capHex(...)`. `Main` had no `sql` command.
- **Change Made**:
  1. Confirmed and preserved `id INTEGER PRIMARY KEY AUTOINCREMENT` and `idx_results_run_id`.
  2. Removed 4,096-byte truncation in `ResultStore.save(...)`.
  3. Ensured SQLite write/commit exceptions are propagated to abort the test and surface as exit code 2.
  4. Added `sql` command to `Main.java` with argument parsing (`sql "<QUERY>" [db]` or `--db <db>`).
  5. Implemented `validateReadOnlyQuery` strictly disallowing write/DDL keywords (`INSERT`, `UPDATE`, `DELETE`, `DROP`, `ALTER`, `CREATE`, `REPLACE`, `TRUNCATE`, `ATTACH`, `DETACH`, `VACUUM`, `REINDEX`) and multi-statement injection (`;`).
  6. Implemented ASCII table rendering with column headers, column width alignment, and row counts.
  7. Documented DB Browser for SQLite workflow.
- **Files Affected**:
  - `src/main/java/com/bel/uarttester/ResultStore.java`
  - `src/main/java/com/bel/uarttester/Main.java`
  - `src/test/java/com/bel/uarttester/MainSqlTest.java` (New)
  - `src/test/java/com/bel/uarttester/ResultStoreTest.java`
  - `README.md`
- **Test Performed**:
  - `MainSqlTest`: read-only query execution, write/DDL rejection, multi-statement injection rejection, empty query rejection, missing DB rejection.
  - `ResultStoreTest`: 5,000-byte untruncated storage verification.
  - CLI execution: `java -jar ... sql "SELECT id, run_id, template, array_no, test_case_id, verdict FROM results ..."`
- **Result**: Queries format properly as aligned tables. Write attempts fail immediately with exit code 2.
- **Supporting Evidence**:
  - `MainSqlTest`: 5/5 tests pass.
  - ASCII table CLI verification output:
    ```
    id | run_id               | template         | array_no | test_case_id | verdict
    ---+----------------------+------------------+----------+--------------+--------
    17 | 20261123_190527_bbc8 | wildcard-sensor  | 1        | TC-01        | PASS   
    ...
    (10 rows)
    ```
- **Status**: **VERIFIED**

---

### Phase 6 — CSV Export and Cross-Layer Consistency
- **Requirement**: Preserve `CsvExporter.java`, add `test_case_id` column, ensure RFC 4180 quoting and UTF-8 encoding, untruncated payloads, and perform cross-layer byte-for-byte consistency verification across Log, SQLite, and CSV.
- **Existing Implementation**: CSV lacked `test_case_id` column.
- **Change Made**:
  1. Updated `CsvExporter.java` header to `id,run_id,timestamp,template,array_no,test_case_id,sent,received,expected,latency_ms,verdict,detail`.
  2. Ensured parent directories of output CSV are automatically created if missing.
  3. Formatted latency with `Locale.US` to prevent locale-specific decimal separator collisions.
  4. Added `CrossLayerConsistencyTest.java` to verify 100% byte-for-byte fidelity across logs, database, and CSV.
- **Files Affected**:
  - `src/main/java/com/bel/uarttester/CsvExporter.java`
  - `src/test/java/com/bel/uarttester/ResultStoreAndExportTest.java`
  - `src/test/java/com/bel/uarttester/CrossLayerConsistencyTest.java` (New)
- **Test Performed**: Automated test running 3 arrays and verifying `run_id`, `array_no`, `test_case_id`, `sent`, `received`, `expected`, and `verdict` identically across log file, SQLite query, and CSV.
- **Result**: Byte-for-byte identity confirmed across all three persistence layers.
- **Supporting Evidence**: `CrossLayerConsistencyTest` passes; 17 rows exported to CSV in CLI test with all fields matching.
- **Status**: **VERIFIED**

---

### Phase 7 — Regression & Reliability Testing
- **Requirement**: Validate entire backend across template parsing, device rules, verifiers, framing, checksums, fault injection, multi-array chunking, large payloads, and all templates.
- **Existing Implementation**: 60 unit tests.
- **Change Made**:
  1. Maintained all existing 60 tests.
  2. Added 27 new tests covering `BaseVerifier`, `UartByteReceiver`, `MainSql`, `CrossLayerConsistency`, and `LargeInputTest`.
  3. Added stress testing (20,000 array persistence) and large input handling (1,024 bytes and 1 MB payload).
- **Files Affected**:
  - All test files under `src/test/java/com/bel/uarttester/`.
- **Test Performed**: Full test suite execution via `mvn clean test`.
- **Result**: **87 tests run, 0 failures, 0 errors, 0 skipped**.
- **Supporting Evidence**: Surefire test execution logs (`BUILD SUCCESS`, total time: 14.63s).
- **Status**: **VERIFIED**

---

### Phase 8 — Review Readiness on Windows
- **Requirement**: Standalone execution on Windows laptop without IDE, hardcoded paths, or virtual COM port drivers. Verified CLI commands, exit codes (`0`, `1`, `2`), PowerShell quoting, and classpath execution.
- **Change Made**: Verified all CLI commands with executable uber JAR. Handled missing directories automatically. Documented Windows PowerShell quoting (`"-Duarttester.out=..."`) and external `-cp` syntax.
- **Test Performed**: Tested each CLI mode in sandbox:
  1. External verifier compilation & classpath run: exit code `0`.
  2. Single template loopback: exit code `0`.
  3. Multi-array loopback: exit code `0`.
  4. Batch directory run: exit code `1` (7 pass, 3 intentional failures).
  5. Port discovery (`ports`): exit code `0`.
  6. Result viewer (`results`): exit code `0`.
  7. SQL query (`sql`): exit code `0`.
  8. CSV export (`export`): exit code `0`.
  9. Invalid syntax: exit code `2`.
- **Result**: All exit codes and CLI output formats verified.
- **Supporting Evidence**: Step-by-step CLI execution transcript.
- **Status**: **VERIFIED**

---

## Deliverables Summary

| File | Type | Description |
|:---|:---|:---|
| `README.md` | Updated Documentation | Removed truncation claims; documented `BaseVerifier`, `byteTimeoutMs`, `(TC-XX)`, `sql` CLI, DB Browser, and Windows execution. |
| `BEL_BACKEND_REVIEW_REPORT.md` | Audit & Verification Report | Full phase-by-phase implementation details and supporting evidence. |
| `BEL_REVIEW_DEMO.md` | Mentor Demonstration Guide | Step-by-step verification commands, expected outputs, and troubleshooting. |
| `src/main/java/.../BaseVerifier.java` | Core Framework Class | Abstract parent class for custom verifiers with template method and protocol helpers. |
| `src/main/java/.../UartByteReceiver.java` | Core Framework Class | Dedicated byte receiver with per-byte and overall timeout enforcement. |
| `src/main/java/.../UartTimeoutException.java` | Core Exception Class | Detailed timeout exception preserving partial bytes and awaited index. |
| `src/main/java/.../Main.java` | CLI Enhancements | Added read-only `sql` command with ASCII table rendering. |
| `src/main/java/.../TestLog.java` | Logger Hardening | Removed 32-byte cap; UTF-8 `BufferedWriter` with flush and error propagation. |
| `src/main/java/.../ResultStore.java` | Storage Hardening | Removed 4,096-byte cap; added `test_case_id` column and migration. |
| `src/main/java/.../CsvExporter.java` | Exporter Hardening | Added `test_case_id` column; auto-creates output directories. |
| `src/test/java/.../*.java` | Automated Test Suite | Expanded from 60 to 87 tests covering all requirements. |

---

## Final Verdict

**VERIFIED**  
The UART Communication Protocol Simulation and Testing Framework has been hardened in strict compliance with the BEL mentor's feedback and design principles. The implementation is demonstrably reliable, maintainable, backward-compatible, and ready for review on any Windows developer environment.
