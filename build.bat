@echo off
rem Builds the OpenFish plugin jar into target\.
rem Usage: build.bat [extra Maven arguments, e.g. -DskipTests]
setlocal
cd /d "%~dp0"

where mvn >nul 2>nul
if errorlevel 1 (
    echo [OpenFish] Maven was not found on PATH.
    echo Install Maven 3.9+ with a Java 21+ JDK and try again.
    exit /b 1
)

call mvn -B clean package %*
if errorlevel 1 (
    echo [OpenFish] Build failed.
    exit /b 1
)

set "JAR="
for %%f in ("target\OpenFish-*.jar") do set "JAR=%%~ff"
if not defined JAR (
    echo [OpenFish] The build finished but no OpenFish jar was produced.
    exit /b 1
)

echo.
echo [OpenFish] Built %JAR%
endlocal
