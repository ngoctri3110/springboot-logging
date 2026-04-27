@REM Maven Wrapper for Windows
@echo off
setlocal

set MAVEN_CMD=mvn
where mvn >nul 2>&1
if %ERRORLEVEL% EQU 0 (
    %MAVEN_CMD% %*
) else (
    echo Maven not found on PATH. Please install Maven or use a Docker build.
    exit /b 1
)
