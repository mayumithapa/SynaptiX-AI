@echo off
setlocal
set "JAVA_HOME=C:\Users\mayumi.thapa\AppData\Local\Programs\jdk21\jdk-21.0.13.1+2"
set "PATH=%JAVA_HOME%\bin;%PATH%"
cd /d "%~dp0"
if not exist SynaptixAgent.class (
    echo Compiling...
    javac SynaptixAgent.java || goto :error
)
start "SynaptiX AI" javaw SynaptixAgent
exit /b 0

:error
echo Build failed.
pause
exit /b 1
