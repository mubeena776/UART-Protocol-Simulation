# Final BEL Verification Report

## Scope
The uploaded repository was extended with a React/TypeScript frontend and a Java localhost HTTP adapter. Existing Java UART execution remains the source of test verdicts.

## Implemented
- React workspace with Overview, Run, Templates, Results and SQL Explorer screens.
- API endpoints for health, template CRUD, port discovery, asynchronous execution, jobs, results, logs, read-only SQL and CSV export.
- Localhost binding, bounded request bodies, template filename/path checks, single-run execution queue, query timeouts and bounded result output.
- Serial runs can select from currently detected ports; loopback remains the no-hardware path.
- SQL validation tightened to reject comments, multi-statements, writable PRAGMAs and non-SELECT EXPLAIN statements. The API uses a read-only SQLite connection and `PRAGMA query_only=ON`.
- Existing CLI entry point and template format preserved.

## Verification performed in this workspace
- All Java main sources compiled with `javac` against a minimal local `jSerialComm` compile-time stub. This checks Java syntax and type consistency but is not a substitute for compiling against the real jSerialComm dependency.
- Started `ApiServer` with that stub and confirmed `GET /api/health` returns a healthy JSON response.
- Exercised SQL validation: normal SELECT and `PRAGMA table_info` accepted; writable PRAGMA, SQL comments, EXPLAIN DELETE and multi-statement input rejected.
- Inspected the original repository Git history and created the local working branch `feature/react-uart-console`.

## Design-reference limitation
The requested Oxfords repository files and exact commit SHA could not be retrieved from this environment. `OXFORDS_EVIDENCE.md` records the limitation; the UI is restrained but must not be described as fully Oxfords-audited.

## Not yet independently verified
Maven is not installed in this workspace. `npm install` timed out and the offline npm cache does not contain the required packages. Therefore `mvn clean test`, a real Maven package, `npm test`, `npm run build`, browser E2E tests and a live SQLite-backed loopback run have not been completed here. Do not treat the pre-existing `target/` reports included in the upload as a fresh test run.

## Required local verification
1. Run `mvn clean test` from the repository root.
2. Run `mvn package`.
3. Run `npm install` and `npm test`, then `npm run build` in `frontend/`.
4. Start `java -cp target/uart-protocol-tester-1.0-SNAPSHOT.jar com.bel.uarttester.ApiServer`.
5. Start the frontend with `npm run dev` in `frontend/`.
6. Execute `multi-array.properties` in loopback mode and confirm PASS rows, logs, SQL results and CSV export.
7. Execute `timeout.properties` in loopback mode and confirm timeout diagnostics and FAIL persistence.
