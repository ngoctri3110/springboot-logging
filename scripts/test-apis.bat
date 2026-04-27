@echo off
setlocal EnableDelayedExpansion
REM ===========================================================
REM test-apis.bat — Generate log traffic by calling all demo APIs
REM Usage: scripts\test-apis.bat [base_url] [iterations]
REM ===========================================================

set BASE_URL=%1
if "%BASE_URL%"=="" set BASE_URL=http://localhost:8080

set ITERATIONS=%2
if "%ITERATIONS%"=="" set ITERATIONS=5

echo =============================================
echo  Spring Boot Logging — API Test Script
echo  Base URL:   %BASE_URL%
echo  Iterations: %ITERATIONS%
echo =============================================
echo.

for /L %%i in (1,1,%ITERATIONS%) do (
    echo --- Iteration %%i / %ITERATIONS% ---

    echo [1] GET /api/users
    curl -s %BASE_URL%/api/users
    echo.

    echo [2] GET /api/users/1
    curl -s %BASE_URL%/api/users/1
    echo.

    echo [3] GET /api/users/2
    curl -s %BASE_URL%/api/users/2
    echo.

    echo [4] GET /api/users/999 (not found)
    curl -s %BASE_URL%/api/users/999
    echo.

    echo [5] GET /api/orders
    curl -s %BASE_URL%/api/orders
    echo.

    echo [6] GET /api/orders/%%i
    curl -s %BASE_URL%/api/orders/%%i
    echo.

    echo [7] POST /api/orders (create new order)
    curl -s -X POST %BASE_URL%/api/orders -H "Content-Type: application/json" -d "{\"productName\":\"Item-%%i\",\"quantity\":%%i,\"price\":99.99}"
    echo.

    REM Slow endpoint every 3rd iteration
    set /a MOD3=%%i %% 3
    if !MOD3! EQU 0 (
        echo [8] GET /api/orders/slow
        curl -s %BASE_URL%/api/orders/slow
        echo.
    )

    REM Non-existent order every 4th iteration
    set /a MOD4=%%i %% 4
    if !MOD4! EQU 0 (
        echo [9] GET /api/orders/999 (not found)
        curl -s %BASE_URL%/api/orders/999
        echo.
    )

    REM Invalid order every 5th iteration
    set /a MOD5=%%i %% 5
    if !MOD5! EQU 0 (
        echo [10] POST /api/orders (invalid)
        curl -s -X POST %BASE_URL%/api/orders -H "Content-Type: application/json" -d "{\"productName\":\"BadItem\",\"quantity\":0,\"price\":10.00}"
        echo.
    )

    echo.
    timeout /t 1 /nobreak >nul
)

echo =============================================
echo  Done! Check the following UIs:
echo    Kibana:  http://localhost:5601
echo    Zipkin:  http://localhost:9411
echo    Grafana: http://localhost:3000 (admin/admin)
echo =============================================
