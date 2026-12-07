@echo off
set JAVA_HOME=C:\Users\pujain\OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2\jdk-21.0.13.1+2
set PATH=%JAVA_HOME%\bin;%PATH%
set MVN=C:\Users\pujain\.m2\wrapper\dists\apache-maven-3.10.2-manual\apache-maven-3.10.2\bin\mvn.cmd
cd /d "c:\Theragenx\case-intake-exercise\backend"
call "%MVN%" clean compile "-Dmaven.compiler.showDeprecation=true" > "c:\Theragenx\case-intake-exercise\xlint.log" 2>&1
