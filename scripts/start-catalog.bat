@echo off
REM 启动 catalog 服务（场馆 / 场次只读）。需先启动 Nacos 与 MySQL / Redis。
REM   set MYSQL_PASSWORD=你的密码
REM   set REDIS_PASSWORD=你的密码
REM 端口 8082；单体通过 Nacos + Feign 调用它，直接访问 /internal/** 需要 X-Internal-Token。
if "%MYSQL_PASSWORD%"=="" (
    echo [ERROR] 请先设置 MYSQL_PASSWORD 环境变量
    exit /b 1
)
if "%REDIS_PASSWORD%"=="" (
    echo [ERROR] 请先设置 REDIS_PASSWORD 环境变量
    exit /b 1
)

chcp 65001 >nul
set MAVEN_OPTS=-Dfile.encoding=UTF-8

cd /d "%~dp0.."
mvn -f catalog-service/pom.xml spring-boot:run
