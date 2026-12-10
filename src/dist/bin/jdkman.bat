@echo off
setlocal
set "APP_HOME=%~dp0.."

set "JAVA=%APP_HOME%\runtime\bin\java.exe"
if not exist "%JAVA%" set "JAVA=java"
if not defined JDKMAN_HOME set "JDKMAN_HOME=%USERPROFILE%\.jdkman"

"%JAVA%" --enable-native-access=ALL-UNNAMED -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar "%APP_HOME%\jdkman.jar" --spring.shell.history.name="%JDKMAN_HOME%\history.log" %*
exit /b %ERRORLEVEL%
