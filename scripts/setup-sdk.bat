@echo off
rem Jalankan sekali saat online. Command-line Tools sudah diekstrak ke
rem %ANDROID_HOME%\cmdline-tools\latest
if "%ANDROID_HOME%"=="" set ANDROID_HOME=C:\Android\sdk
rem Nama paket dibaca dari file: tanda ";" bisa terpotong di .bat
call "%ANDROID_HOME%\cmdline-tools\latest\bin\sdkmanager.bat" --sdk_root="%ANDROID_HOME%" --package_file="%~dp0packages.txt"
pause
