# UART Protocol Tester

A reusable, template-driven Java framework for UART communication protocol simulation, testing, and verification. The tool loads plain-text `.properties` templates, chunks byte streams through a fixed-size `FrameBuffer`, frames and transmits each array over UART (in-memory loopback or real hardware serial port), verifies replies against configurable rules and wildcards, logs structured trace events with daily rotation, and persists execution metrics and failure diagnostics to SQLite before processing subsequent frames.

---

## Architecture Overview

```
                      +-------------------+
                      |   Template (.prop)|
                      +---------+---------+
                                |
             +------------------+------------------+
             |                                     |
   +---------v---------+                 +---------v---------+
   |    FrameBuffer    |                 |    FrameCodec     |
   | (multi-array split|                 | (framing/checksum)|
   +---------+---------+                 +---------+---------+
             |                                     |
             +------------------+------------------+
                                |
                      +---------v---------+
                      |    TestRunner     |
                      +----+---------+----+
                           |         |
          +----------------+         +----------------+
          |                                           |
+---------v---------+                       +---------v---------+
|     UartPort      |                       |     Verifier      |
| (Loopback/Serial) |                       | (BaseVerifier/    |
+---------+---------+                       |  Exact/Nibble/FQCN|
          |                                 +-------------------+
+---------v---------+
| UartByteReceiver  |
| (per-byte timeout)|
+---------+---------+
          |
+---------v---------+
|  DeviceSimulator  |
|  (Rule + Faults)  |
+---------+---------+
          |
+---------v---------+         +-------------------+
|      TestLog      |         |    ResultStore    |
| (console + files  |         | (SQLite + Latency |
|  untruncated)     |         |  + test_case_id)  |
+-------------------+         +---------+---------+
                                        |
                              +---------v---------+
                              |    CsvExporter    |
                              | (RFC 4180 export) |
                              +-------------------+
```

- **`Template`**: Loads and validates protocol parameters, framing rules, fault injection settings, and byte sequences.
- **`FrameBuffer`**: Splits arbitrary-length payloads into fixed `arraySize` blocks for sequential transmission.
- **`FrameCodec`**: Encodes raw payloads into framed packets (`frameStart`, `frameLength`, `checksum`, `frameEnd`) and decodes responses.
- **`UartPort`**: Transport interface implemented by `SerialUartPort` (jSerialComm) and `LoopbackUartPort` (in-memory queues with optional baud timing).
- **`UartByteReceiver`**: Dedicated byte receiver that obtains bytes individually from `UartPort`, applies configurable `byteTimeoutMs` and overall `timeoutMs`, and throws `UartTimeoutException` preserving partial bytes.
- **`DeviceSimulator` & `DeviceRule`**: Simulated UART peer executing behavioral rules (`NIBBLE_SWAP`, `ECHO`, `ADD:<hex>`, `XOR:<hex>`, `FIXED:<hex>`) and configurable fault injections (`faultDelayMs`, `faultDrop`, `faultCorrupt`, `faultPartialBytes`).
- **`Verifier` & `BaseVerifier`**: Verification engine with abstract base class `BaseVerifier`, built-in verifiers (`EXACT_MATCH` with `??` wildcards, `NIBBLE_SWAP`), and custom verifiers via reflection.
- **`TestLog`**: Standardized event logger writing aligned lines to console and daily rotated log files with complete untruncated hex logging and `(TC-XX)` test case tags.
- **`ResultStore` & `CsvExporter`**: Persists run batches to SQLite (`data/results.db`) with auto-increment ID, run IDs, `test_case_id`, latency measurements, untruncated payloads, failure diagnostics, WAL mode, built-in read-only `sql` command, and RFC 4180 CSV export.

---

## Build and Package

Requirements: Java 17+ and Maven.

```shell
# Run test suite
mvn clean test

# Build executable shaded JAR
mvn clean package
```

The build produces a self-contained executable shaded JAR at `target/uart-protocol-tester-1.0-SNAPSHOT.jar`.

---

## CLI Modes & Usage

### 1. Single Template Execution
```shell
# In-memory loopback simulation (default driver-free mode)
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/nibble-swap.properties loopback

# Hardware / virtual serial port mode
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/nibble-swap.properties
```

### 2. Batch Execution
Executes all `*.properties` templates in a directory sequentially and displays a summary table:
```shell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/ loopback
```

### 3. Port Discovery
Lists all detected system serial ports and descriptive names (exits with code 0):
```shell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar ports
```

### 4. Viewing Stored Results
Displays recent test runs from the SQLite database with run ID, timestamps, hex exchanges, test case IDs, latency, and verdicts:
```shell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar results
# Or specify database file path:
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar results path/to/results.db
```

### 5. Built-in SQL Querying
Executes read-only SQL queries (`SELECT`, `PRAGMA table_info`, `EXPLAIN`) and renders an aligned ASCII table:
```shell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar sql "SELECT id, run_id, template, array_no, test_case_id, verdict FROM results ORDER BY id DESC LIMIT 10;"
# Or specify database file path:
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar sql "SELECT * FROM results" path/to/results.db
```
Write and DDL statements (`INSERT`, `UPDATE`, `DELETE`, `DROP`, `ALTER`, etc.) and multi-statement injection (`;`) are strictly rejected with exit code 2.

### 6. CSV Export
Exports SQLite records to RFC 4180-compliant CSV including `test_case_id`:
```shell
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar export target/report.csv
# Or specify database file path:
java -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar export target/report.csv path/to/results.db
```

---

## Inspecting Database with DB Browser for SQLite

Developers can inspect the SQLite database file (`data/results.db`) using the free, open-source GUI tool **DB Browser for SQLite** (https://sqlitebrowser.org/):
1. Launch **DB Browser for SQLite**.
2. Click **Open Database** and navigate to `data/results.db` (or your redirected `-Duarttester.out` path).
3. Switch to the **Browse Data** tab and select the `results` table to view all recorded exchanges, timestamps, untruncated hex payloads, and `test_case_id` columns.
4. Switch to the **Execute SQL** tab to run custom analytical queries.

---

## Redirecting Output Directory (`-Duarttester.out`)

You can redirect where `logs/` and `data/` are written using the `uarttester.out` system property:

```shell
# In Windows PowerShell, quote the system property argument:
java "-Duarttester.out=target/output" -jar target/uart-protocol-tester-1.0-SNAPSHOT.jar templates/nibble-swap.properties loopback
```
When specified:
- Run logs are written to `<output>/logs/run-YYYY-MM-DD.log`
- Device logs are written to `<output>/logs/device-YYYY-MM-DD.log`
- SQLite results are stored in `<output>/data/results.db`
- `results`, `sql`, and `export` CLI commands default to `<output>/data/results.db`

---

## Exit Codes

- `0`: All array frames completed and passed verification (or `ports`, `results`, `sql`, `export` succeeded).
- `1`: Test completed, but at least one array frame failed verification or timed out.
- `2`: CLI syntax error, invalid template configuration, empty template directory, SQL write/DDL violation, port open failure, custom verifier exception, or fatal runtime error.

---

## Template Key Reference

Templates are standard UTF-8 `.properties` files:

| Key | Required | Default | Description |
|:---|:---|:---|:---|
| `name` | No | File basename | Identifier for the test scenario |
| `port` | Yes | - | Serial port name (e.g., `COM5`, `/dev/ttyUSB0`) |
| `baud` | Yes | - | Baud rate (positive integer, e.g., `9600`, `115200`) |
| `dataBits` | Yes | - | Data bits: `5`, `6`, `7`, or `8` |
| `parity` | Yes | - | Parity mode: `none`, `even`, or `odd` (case-insensitive) |
| `stopBits` | Yes | - | Stop bits: `1` or `2` |
| `arraySize`| No | `8` | Payload chunk size in bytes (`> 0`; max 255 if `frameLength=true`) |
| `send` | Yes | - | Space-separated hex bytes to transmit (`00`–`FF`) |
| `expect` | Yes | - | Space-separated hex bytes (`00`–`FF`) or `??` wildcards expected |
| `verify` | Yes | - | Verifier: `NIBBLE_SWAP`, `EXACT_MATCH`, or custom class FQCN |
| `device` | No | `NIBBLE_SWAP`| Simulator rule: `NIBBLE_SWAP`, `ECHO`, `ADD:<hex>`, `XOR:<hex>`, `FIXED:<hex>`, `SILENT` |
| `timeoutMs`| Yes | - | Overall response deadline per array frame in milliseconds (`> 0`) |
| `byteTimeoutMs`| No | `timeoutMs` | Per-byte receive timeout in milliseconds (`> 0`) |
| `frameStart`| No | None | Optional frame start hex byte (e.g., `AA`) |
| `frameLength`| No | `false` | When `true`, includes 1-byte payload length in frame wire header |
| `checksum` | No | `NONE` | Checksum algorithm: `NONE`, `XOR`, `SUM` (modulo 256), or `CRC8` (polynomial 0x07) |
| `frameEnd` | No | None | Optional frame end hex byte (e.g., `55`) |
| `faultDelayMs`| No | `0` | Simulator response delay in milliseconds |
| `faultDrop`| No | `false` | When `true`, simulator drops reply entirely |
| `faultCorrupt`| No | `NONE` | Injects bit flip: `NONE` or `FLIP_BIT:<byteIndex>` (e.g., `FLIP_BIT:1`) |
| `faultPartialBytes`| No | `0` | If `> 0`, simulator transmits only the first `N` bytes of reply |
| `baudTiming`| No | `false` | When `true`, loopback simulates physical UART bit transmission delays |

---

## Log Format & Full Payload Logging

Logs are written simultaneously to console and daily rotated UTF-8 log files with immediate flushing:
- `logs/run-YYYY-MM-DD.log`: Master test runner execution log
- `logs/device-YYYY-MM-DD.log`: Device simulator event log

### Line Format
```
YYYY-MM-DD HH:mm:ss.SSS | SOURCE | EVENT   | full hex bytes | detail
```
- `SOURCE`: `TESTER` or `DEVICE`
- `EVENT`: `SEND`, `RECEIVE`, `RESULT`, `INFO`, `WARN`, `ERROR`
- `full hex bytes`: Full byte array formatted in uppercase hex without truncation.
- `detail`: Array index, test case ID tag `(TC-XX)`, latency measurement, or diagnostic messages.

Example:
```
2026-11-23 19:05:26.479 | TESTER | SEND    | 01 02 03 04 | Array 1/3 (TC-01)
2026-11-23 19:05:26.482 | TESTER | RECEIVE | 10 20 30 40 | Array 1/3 (TC-01)
2026-11-23 19:05:26.489 | TESTER | RESULT  | 10 20 30 40 | Array 1/3 (TC-01): PASS (1.35 ms)
```

---

## Adding a Custom Verifier (`BaseVerifier`)

Developers can inherit `BaseVerifier` to implement protocol-specific verification logic. `BaseVerifier` provides a template method validating null inputs and exposes reusable protocol helpers:

```java
package com.bel.custom;

import com.bel.uarttester.BaseVerifier;
import java.util.Arrays;

public class HeaderChecksumVerifier extends BaseVerifier {
    @Override
    protected boolean verifyPayload(byte[] sent, byte[] received, byte[] expected) {
        // Enforce invariants and helper assertions
        requireMinLength(received, 2, "received");
        if (!hasHeader(received, (byte) 0xAA)) {
            return false;
        }
        return Arrays.equals(received, expected);
    }
}
```

### Compiling and Running External Custom Verifiers
Because `java -jar` ignores `-cp` on the JVM, invoke external classes using `-cp`:

```powershell
# 1. Compile custom verifier against framework JAR
javac -cp "target/uart-protocol-tester-1.0-SNAPSHOT.jar" -d custom-classes MyCustomVerifier.java

# 2. Run Main using -cp (combining JAR and custom classes)
java -cp "target/uart-protocol-tester-1.0-SNAPSHOT.jar;custom-classes" com.bel.uarttester.Main my-template.properties loopback
```

---

## SQLite Database Schema

The SQLite database (`data/results.db`) is configured with WAL mode (`PRAGMA journal_mode=WAL;`), safe additive schema migration, transaction batching, and full untruncated payload storage:

| Column | Type | Description |
|:---|:---|:---|
| `id` | `INTEGER PRIMARY KEY AUTOINCREMENT` | Unique sequence ID |
| `run_id` | `TEXT` | Unique execution identifier (e.g., `20261123_190526_bc5c`) |
| `created_at` | `TEXT NOT NULL` | ISO-8601 timestamp |
| `template` | `TEXT NOT NULL` | Name of the template |
| `array_no` | `INTEGER NOT NULL` | 1-based index of the array in multi-array test |
| `test_case_id` | `TEXT DEFAULT ''` | Test case identifier (e.g., `TC-01`, `TC-02`) |
| `sent` | `TEXT NOT NULL` | Transmitted hex bytes (untruncated) |
| `received` | `TEXT NOT NULL` | Received hex bytes (untruncated) |
| `expected` | `TEXT NOT NULL` | Expected hex bytes (untruncated) |
| `latency_ms` | `REAL DEFAULT 0` | Round-trip latency in milliseconds |
| `verdict` | `TEXT NOT NULL` | `PASS` or `FAIL` |
| `detail` | `TEXT DEFAULT ''` | Failure diagnostic string on failure; empty on pass |

Indexes:
- `idx_results_tpl_time` on `(template, created_at)`
- `idx_results_run_id` on `(run_id)`

---

## Honest Limitations

- **Loopback Simulation vs. Hardware UART**: `LoopbackUartPort` provides thread-safe, in-memory queue transport with optional baud-rate bit delay timing. However, it operates in-process and does not model physical electrical signal characteristics such as bus noise, line reflections, voltage drop, start/stop bit skew, or hardware buffer overruns.
- **Real Serial Port Testing**: Hardware serial port support is fully implemented using `SerialUartPort` via `jSerialComm`. However, in this development and CI container environment, real physical serial hardware and virtual serial port drivers are unavailable, so serial port communication is validated via unit mocks and loopback simulation.


---

## Full-Stack Web Console

The repository includes a React + TypeScript web interface backed by the existing Java UART engine.

### Requirements
- Java 17+
- Maven 3.8+
- Node.js 18+ and npm

### Start on Windows
1. Build the Java application from the repository root:
   ```powershell
   mvn clean test package
   ```
2. Start the local API in a terminal:
   ```powershell
   .\start-api.bat
   ```
3. In a second terminal, start the React application:
   ```powershell
   .\start-frontend.bat
   ```
4. Open the Vite URL shown in the terminal (normally `http://127.0.0.1:5173`).

### Start manually
Terminal 1 (repository root):
```shell
mvn clean package
java -cp target/uart-protocol-tester-1.0-SNAPSHOT.jar com.bel.uarttester.ApiServer 8765
```
Terminal 2:
```shell
cd frontend
npm install
npm run dev
```

### Web console features
- Overview with persisted execution metrics, recent records, detected serial ports and quick-run.
- Run tests through loopback simulation or a configured serial port.
- Create and edit `.properties` templates with validation by the Java `Template` loader.
- Browse SQLite results and export CSV.
- Execute bounded read-only SQL queries.
- Inspect recent communication logs and asynchronous run status.

The API binds only to `127.0.0.1:8765`. The frontend development server proxies `/api` requests to it. Loopback mode requires no UART adapter. All UART framing, simulation and PASS/FAIL decisions remain in the Java backend.

See `FRONTEND_IMPLEMENTATION_REPORT.md` and `FINAL_BEL_VERIFICATION_REPORT.md` for implementation and verification details.
