# ==============================================================================
# Acadion Ecosystem - Automated Local Startup Script (PowerShell)
# Launches all 4 microservices in dedicated terminal windows
# ==============================================================================

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "==================================================" -ForegroundColor Cyan
Write-Host " Starting Acadion Complete Ecosystem (4 Services) " -ForegroundColor Cyan
Write-Host "==================================================" -ForegroundColor Cyan

# 1. Terminal 1: Python RAG & ML Microservice (Port 5000)
Write-Host "[1/4] Starting Python RAG & ML Microservice (Port 5000)..." -ForegroundColor Yellow
Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$Root\educate\logs'; python app.py"

Start-Sleep -Seconds 2

# 2. Terminal 2: Python PPT Generator API (Port 8001)
Write-Host "[2/4] Starting Python PPT Generator API (Port 8001)..." -ForegroundColor Yellow
Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$Root\educate\services\ppt-generator-api'; uvicorn app.main:app --host 0.0.0.0 --port 8001 --reload"

Start-Sleep -Seconds 2

# 3. Terminal 3: Spring Boot Backend (Port 8080)
Write-Host "[3/4] Starting Spring Boot Backend (Port 8080)..." -ForegroundColor Yellow
Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$Root\educate\backend'; .\mvnw.cmd spring-boot:run"

Start-Sleep -Seconds 3

# 4. Terminal 4: React Vite Frontend (Port 5173)
Write-Host "[4/4] Starting React Vite Frontend (Port 5173)..." -ForegroundColor Yellow
Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd '$Root\educate\frontend'; npm run dev"

Write-Host "==================================================" -ForegroundColor Green
Write-Host " All 4 services successfully triggered!" -ForegroundColor Green
Write-Host " - Frontend UI:          http://localhost:5173" -ForegroundColor White
Write-Host " - Backend API:          http://localhost:8080" -ForegroundColor White
Write-Host " - RAG & ML Microservice: http://localhost:5000" -ForegroundColor White
Write-Host " - PPT Generator API:    http://localhost:8001" -ForegroundColor White
Write-Host "==================================================" -ForegroundColor Green
