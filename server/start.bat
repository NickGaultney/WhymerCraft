@echo off
cd /d "%~dp0"
"java\jdk-25.0.5.1+2\bin\java.exe" -Xms6G -Xmx6G -XX:+UseG1GC -XX:+UseCompactObjectHeaders -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem -jar paper-26.4.1-94.jar --nogui
rem Puts a prepared lobby in place once the server has stopped. The old one is kept in lobby-before-update.
if not exist "lobby-update\overworld\" goto done
if exist "lobby-before-update\" goto done
mkdir "lobby-before-update"
move "lobby\dimensions\minecraft\overworld" "lobby-before-update\overworld" >nul || (rmdir "lobby-before-update" & echo The lobby is still in use, so it was not updated. & goto done)
move "lobby-update\overworld" "lobby\dimensions\minecraft\overworld" >nul || (move "lobby-before-update\overworld" "lobby\dimensions\minecraft\overworld" & rmdir "lobby-before-update" & goto done)
rmdir "lobby-update"
echo The new lobby is in place. Run start.bat to play on it.
:done
pause
