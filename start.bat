@echo off
chcp 65001 >nul
cd /d "%~dp0"
title 南航教务通知 · 手机端
node --version >nul 2>&1
if errorlevel 1 (
  echo [x] 未检测到 Node.js，请先安装 https://nodejs.org/  ^(18 及以上^)
  pause
  exit /b 1
)
echo 正在启动，浏览器稍后会自动打开…
start "" http://localhost:8787
node server.mjs
pause
