# Frontend Implementation Report

## Delivered structure
- `frontend/`: React 18 + TypeScript + Vite application.
- `src/main/java/com/bel/uarttester/ApiServer.java`: localhost HTTP adapter for the existing Java engine.
- Existing CLI, UART protocol engine, simulator, verifiers, SQLite schema and template format are retained.

## Frontend screens
- Overview: API connection state, execution counts from persisted results, recent exchanges, serial-port discovery and quick-run controls.
- Run test: loopback or serial execution, asynchronous job status and recent communication logs.
- Templates: list, edit and create `.properties` templates. The Java `Template` loader validates before save.
- Results: persisted SQLite exchanges and CSV export.
- SQL explorer: bounded read-only SQL interface.

## API
`GET /api/health`, `GET /api/templates`, `GET /api/templates/{name}`, `POST /api/templates?name=...`, `PUT /api/templates/{name}`, `GET /api/ports`, `POST /api/runs?template=...&mode=loopback|serial`, `GET /api/jobs/{id}`, `GET /api/results`, `GET /api/logs`, `POST /api/sql`, `GET /api/export`.

The API binds to `127.0.0.1` and accepts a single UART run at a time. The browser development server proxies `/api` to port 8765. Loopback execution uses the existing in-memory simulator and does not require UART hardware.

## Validation status
This report describes implemented source files. Maven and npm builds must be run in an environment with the corresponding toolchains and dependencies available. See `FINAL_BEL_VERIFICATION_REPORT.md` for the current verification record.
