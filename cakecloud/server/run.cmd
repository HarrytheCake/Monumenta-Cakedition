@echo off
rem CakeCloud's local test server: listens on 127.0.0.1 only, data in server\run-data\.
rem   run.cmd                       start on port 8253, then type "pair My PCs" for a pairing code
rem   run.cmd --pair "My PCs"       make an account and print its code at start
rem   run.cmd --help                every option
rem Builds the jar first (Gradle with JDK 25, as the Cake kit needs); the server itself runs on Java 17+.
setlocal
cd /d "%~dp0"
if not defined JAVA_HOME if exist "C:\Program Files\Java\jdk-25.0.4\bin\java.exe" set "JAVA_HOME=C:\Program Files\Java\jdk-25.0.4"
call ..\gradlew.bat :server:jar -q --console=plain
if errorlevel 1 exit /b 1
set "JAR="
for %%f in (build\libs\cakecloud-server-*.jar) do set "JAR=%%f"
if not defined JAR (
	echo server jar not found in build\libs
	exit /b 1
)
set "JAVA=java"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java.exe"
"%JAVA%" -jar "%JAR%" %*
