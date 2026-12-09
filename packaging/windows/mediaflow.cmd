@echo off
setlocal
set "PATH=%~dp0bin;%PATH%"
set "MEDIAFLOW_PACOTE_NATIVO=1"
"%~dp0runtime\python.exe" -m mediaflow %*
