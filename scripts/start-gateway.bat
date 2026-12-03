@echo off
REM 启动 API 网关（8090）。需先启动 Nacos、Redis，以及后端单体。
REM   set REDIS_PASSWORD=你的密码
REM 浏览器入口改为 http://localhost:8090；8081 仍可直连，作为回退通道。
if "%REDIS_PASSWORD%"=="" (
    echo [ERROR] 请先设置 REDIS_PASSWORD 环境变量
    exit /b 1
)

chcp 65001 >nul
set MAVEN_OPTS=-Dfile.encoding=UTF-8

cd /d "%~dp0.."
mvn -f gateway-service/pom.xml spring-boot:run
