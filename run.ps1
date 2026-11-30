# run.ps1 —— win下调试用，一键启动 video_library_go
# 编译 Windows 64位 可执行文件，程序退出后，这个临时文件会被自动清理
$projectDir = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $projectDir

Write-Host "Starting video_library_go ..." -ForegroundColor Cyan
go run -buildvcs=false .