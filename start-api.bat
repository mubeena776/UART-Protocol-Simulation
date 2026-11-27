@echo off
cd /d "%~dp0"
if not exist target\uart-protocol-tester-1.0-SNAPSHOT.jar (
  echo Building backend, please wait...
  call mvn -q clean package -DskipTests
  if errorlevel 1 exit /b 1
)
java -cp target\uart-protocol-tester-1.0-SNAPSHOT.jar com.bel.uarttester.ApiServer 8765
