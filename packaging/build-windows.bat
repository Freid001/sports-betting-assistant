@echo off
rem Builds Sports Betting Assistant as a Windows program with its icon, and a desktop shortcut.
rem Double-click this file, or run it from a terminal. Add -SkipTests to build without running the tests.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-windows.ps1" %*
pause
