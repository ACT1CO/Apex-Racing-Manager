@echo off
setlocal
set "RUNTIME=java.exe"
if defined JAVA_HOME set "RUNTIME=%JAVA_HOME%\bin\java.exe"
"%RUNTIME%" %JAVA_OPTS% %GRADLE_OPTS% -classpath "%~dp0gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%
