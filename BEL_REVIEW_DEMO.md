# Bharat Electronics Limited (BEL) — Review Demonstration Guide

**Project**: UART Communication Protocol Simulation and Testing Framework  
**Organization**: Bharat Electronics Limited (BEL)  
**Target Platform**: Windows 10/11 (PowerShell or Command Prompt), Java 17+, Maven 3.8+

This guide provides step-by-step commands and expected outputs so that a mentor or evaluating engineer can test and verify every feature on a standard Windows developer laptop in under 5 minutes without needing an IDE, physical serial cables, or third-party serial drivers.

---

## 1. Prerequisites and Build Verification

Open PowerShell or Command Prompt in the project root directory:

```powershell
# 1.1 Verify Java and Maven versions
java -version
mvn -version

# 1.2 Run full automated JUnit 5 test suite (87 tests)
mvn clean test

# 1.3 Package executable shaded JAR
mvn clean package
```

**Expected Result**:
- `mvn clean test` reports: `Tests run: 87, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`).
- `mvn clean package` generates `target/uart-protocol-tester-1.0-SNAPSHOT.jar`.

---

## 2. Running Verification Templates (Driver-Free Loopback)

### Step 2.1 — Single Template Execution (Nibble Swap)
Executes a single 4-byte exchange through the in-memory loopback UART simulator:

```powershell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/nibble-swap.properties loopback
```

**Expected Output**:
```
RUN START nibble-swap
2026-11-23 19:05:24.654 | TESTER | INFO    |  | Template loaded: nibble-swap from templates/nibble-swap.properties
2026-11-23 19:05:24.658 | TESTER | INFO    |  | Loopback simulator started (NIBBLE_SWAP)
2026-11-23 19:05:24.670 | TESTER | INFO    |  | Starting test: nibble-swap (1 array)
2026-11-23 19:05:24.680 | TESTER | SEND    | 0A 1B 2C 3D | Array 1/1 (TC-01)
2026-11-23 19:05:24.682 | TESTER | RECEIVE | A0 B1 C2 D3 | Array 1/1 (TC-01)
2026-11-23 19:05:24.689 | TESTER | RESULT  | A0 B1 C2 D3 | Array 1/1 (TC-01): PASS (1.26 ms)
2026-11-23 19:05:24.695 | TESTER | RESULT  |  | ALL ARRAYS PASSED
2026-11-23 19:05:24.695 | TESTER | INFO    |  | Simulator stopped
2026-11-23 19:05:24.695 | TESTER | INFO    |  | Port closed
```
- Notice the zero-padded test case ID tag: `(TC-01)`.
- Process exit code: `0` (`$LASTEXITCODE` in PowerShell, `%ERRORLEVEL%` in CMD).

---

### Step 2.2 — Multi-Array Template Execution
Splits a 12-byte payload into three 4-byte arrays with sequential `(TC-01)`, `(TC-02)`, `(TC-03)` tags:

```powershell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/multi-array.properties loopback
```

**Expected Output**:
```
RUN START multi-array
...
2026-11-23 19:05:26.479 | TESTER | SEND    | 01 02 03 04 | Array 1/3 (TC-01)
2026-11-23 19:05:26.482 | TESTER | RECEIVE | 10 20 30 40 | Array 1/3 (TC-01)
2026-11-23 19:05:26.489 | TESTER | RESULT  | 10 20 30 40 | Array 1/3 (TC-01): PASS (1.35 ms)
2026-11-23 19:05:26.496 | TESTER | SEND    | 05 06 07 08 | Array 2/3 (TC-02)
2026-11-23 19:05:26.497 | TESTER | RECEIVE | 50 60 70 80 | Array 2/3 (TC-02)
2026-11-23 19:05:26.497 | TESTER | RESULT  | 50 60 70 80 | Array 2/3 (TC-02): PASS (0.44 ms)
2026-11-23 19:05:26.498 | TESTER | SEND    | 09 0A 0B 0C | Array 3/3 (TC-03)
2026-11-23 19:05:26.498 | TESTER | RECEIVE | 90 A0 B0 C0 | Array 3/3 (TC-03)
2026-11-23 19:05:26.499 | TESTER | RESULT  | 90 A0 B0 C0 | Array 3/3 (TC-03): PASS (0.43 ms)
2026-11-23 19:05:26.500 | TESTER | RESULT  |  | ALL ARRAYS PASSED
```
- Process exit code: `0`.

---

### Step 2.3 — Batch Directory Execution
Executes all 10 template files in `templates/` sequentially and displays the summary table:

```powershell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/ loopback
```

**Expected Summary Table**:
```
TEMPLATE             | ARRAYS | STATUS
---------------------+--------+-------
add-one              | 1      | PASS  
custom-verifier      | 1      | PASS  
fault-corrupt        | 1      | FAIL  
framed-crc           | 1      | PASS  
multi-array          | 3      | PASS  
my-test              | 1      | PASS  
nibble-swap-fail     | 1      | FAIL  
nibble-swap          | 1      | PASS  
timeout              | 1      | FAIL  
wildcard-sensor      | 1      | PASS  
---------------------+--------+-------
Batch Summary: 7 passed, 3 failed, 0 errors
```
- Process exit code: `1` (cleanly reflects that intentional negative test scenarios failed as expected, with `0 errors`).

---

## 3. Database Inspection and SQL Querying

### Step 3.1 — Recent Results Viewer (`results`)
Displays the most recent array exchanges from SQLite with latency metrics and test case IDs:

```powershell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar results
```

**Expected Output**:
```
ID   | RUN_ID               | TIMESTAMP               | TEMPLATE         | ARRAY_NO | TC_ID   | SENT         | RECEIVED     | EXPECTED     | LATENCY_MS | VERDICT
-----+----------------------+-------------------------+------------------+----------+---------+--------------+--------------+--------------+------------+--------
1    | 20261123_190524_c0d4 | 2026-11-23T19:05:24.693 | nibble-swap      | 1        | TC-01   | 0A 1B 2C 3D  | A0 B1 C2 D3  | A0 B1 C2 D3  | 1.26       | PASS   
2    | 20261123_190526_bc5c | 2026-11-23T19:05:26.494 | multi-array      | 1        | TC-01   | 01 02 03 04  | 10 20 30 40  | 10 20 30 40  | 1.35       | PASS   
...
Latency summary: min = 0.31 ms, avg = 30.47 ms, max = 505.45 ms
```

---

### Step 3.2 — Built-in Read-Only SQL Query (`sql`)
Run custom analytical SQL queries directly against `data/results.db`:

```powershell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar sql "SELECT id, template, array_no, test_case_id, latency_ms, verdict FROM results ORDER BY id DESC LIMIT 5;"
```

**Expected Output**:
```
id | template        | array_no | test_case_id | latency_ms | verdict
---+-----------------+----------+--------------+------------+--------
16 | wildcard-sensor | 1        | TC-01        | 0.40       | PASS   
15 | timeout         | 1        | TC-01        | 505.45     | FAIL   
14 | nibble-swap     | 1        | TC-01        | 0.35       | PASS   
13 | nibble-swap-fail| 1        | TC-01        | 0.37       | FAIL   
12 | my-test         | 1        | TC-01        | 0.35       | PASS   
(5 rows)
```

#### SQL Security Verification (Write/DDL Rejection)
Attempting any write, DDL, or multi-statement query is strictly rejected:

```powershell
# Attempting an INSERT:
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar sql "INSERT INTO results VALUES(999)"
# Returns exit code 2 with:
# "SQL execution error: Write and DDL statements are strictly rejected in read-only SQL mode"

# Attempting multi-statement injection:
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar sql "SELECT 1; DROP TABLE results;"
# Returns exit code 2 with:
# "SQL execution error: Multi-statement queries are strictly disallowed"
```

---

### Step 3.3 — GUI Inspection with DB Browser for SQLite
If desired, view the database graphically:
1. Download **DB Browser for SQLite** (portable or installer from https://sqlitebrowser.org/).
2. Open `data/results.db`.
3. In the **Browse Data** tab, inspect all columns:
   - `id`: Auto-increment integer primary key
   - `run_id`: Execution batch identifier
   - `test_case_id`: Zero-padded test case ID (`TC-01`, etc.)
   - `sent`, `received`, `expected`: Full untruncated hexadecimal payloads
   - `latency_ms`: Round-trip communication latency
   - `verdict` & `detail`: Execution verdict and failure diagnostic string

---

## 4. CSV Export and Data Verification

Export the results table to an RFC 4180-compliant CSV file:

```powershell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar export target/exported_results.csv
```

Inspect the exported CSV file:

```powershell
Get-Content -Head 5 target/exported_results.csv
```

**Expected Output**:
```csv
id,run_id,timestamp,template,array_no,test_case_id,sent,received,expected,latency_ms,verdict,detail
1,20261123_190524_c0d4,2026-11-23T19:05:24.693,nibble-swap,1,TC-01,0A 1B 2C 3D,A0 B1 C2 D3,A0 B1 C2 D3,1.26,PASS,
2,20261123_190526_bc5c,2026-11-23T19:05:26.494,multi-array,1,TC-01,01 02 03 04,10 20 30 40,10 20 30 40,1.35,PASS,
```

---

## 5. External Custom Verifier Demonstration (`BaseVerifier`)

This demonstration proves that an external developer can extend `BaseVerifier` in a separate class, compile it against the JAR without modifying core source code, and run it seamlessly.

### Step 5.1 — Create External Verifier Source
Create a file `ExternalVerifierDemo.java`:

```java
import com.bel.uarttester.BaseVerifier;
import java.util.Arrays;

public class ExternalVerifierDemo extends BaseVerifier {
    @Override
    protected boolean verifyPayload(byte[] sent, byte[] received, byte[] expected) {
        // Enforce invariants and helper methods
        requireMinLength(received, 4, "received");
        // Verify that reply has 0xA0 as header byte and matches expected
        return hasHeader(received, (byte) 0xA0) && Arrays.equals(received, expected);
    }
}
```

### Step 5.2 — Compile External Verifier
Compile against the framework JAR:

```powershell
javac -cp "target/uart-protocol-tester-1.0-SNAPSHOT.jar" ExternalVerifierDemo.java
```

### Step 5.3 — Create Template Referencing External Verifier
Create `demo-template.properties`:

```properties
port=COM5
baud=9600
dataBits=8
parity=none
stopBits=1
arraySize=4
send=0A 1B 2C 3D
expect=A0 B1 C2 D3
verify=ExternalVerifierDemo
device=NIBBLE_SWAP
timeoutMs=2000
```

### Step 5.4 — Execute via Classpath (`-cp`)
> **Note on Windows JVM**: When running custom external classes alongside a JAR, use `java -cp` rather than `java -jar` because `java -jar` ignores the classpath parameter.

```powershell
java -cp "target/uart-protocol-tester-1.0-SNAPSHOT.jar;." com.bel.uarttester.Main demo-template.properties loopback
```

**Expected Result**:
The test dynamically loads `ExternalVerifierDemo`, passes verification, and exits with code `0`.

---

## 6. Serial Port Discovery

To list detected COM ports on a Windows laptop (without opening them):

```powershell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar ports
```

- If no hardware COM ports are plugged in: prints `No serial ports detected.` and exits with code `0`.
- If physical USB-to-UART adapters (e.g., FTDI, CH340, CP2102) are connected: prints the COM port and device description.

---

## 7. Windows Command Quick Reference

| Action | PowerShell Command |
|:---|:---|
| Build | `mvn clean package` |
| Test suite | `mvn clean test` |
| Run template | `java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/nibble-swap.properties loopback` |
| Multi-array | `java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/multi-array.properties loopback` |
| Batch run | `java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/ loopback` |
| View results | `java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar results` |
| SQL query | `java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar sql "SELECT * FROM results LIMIT 5;"` |
| Export CSV | `java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar export results.csv` |
| Custom output dir | `java "-Duarttester.out=C:\my-output" -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/nibble-swap.properties loopback` |
| Check exit code | `$LASTEXITCODE` |
