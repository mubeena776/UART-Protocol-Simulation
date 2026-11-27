#!/usr/bin/env bash
cd "$(dirname "$0")"
[ -f target/uart-protocol-tester-1.0-SNAPSHOT.jar ] || mvn -q clean package -DskipTests || exit 1
java -cp target/uart-protocol-tester-1.0-SNAPSHOT.jar com.bel.uarttester.ApiServer 8765 &
API=$!; trap "kill $API" EXIT
cd frontend && { [ -d node_modules ] || npm install; } && npm run dev
