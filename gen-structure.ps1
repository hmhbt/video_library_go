# 新增文件后运行： .\gen-structure.ps1
param(
    [string]$Root = $PSScriptRoot,
    [string]$Out  = 'STRUCTURE.md',
    [switch]$NoReadme
)
if (-not $Root) { $Root = (Get-Location).Path }   # 整段粘进控制台时兜底

# 按「目录名」过滤，任何层级同名都跳过
$skip = @('.git','.gradle','.idea','build','dist','bin','obj','node_modules',
'__pycache__','.next','.vs','captures','.cxx')

function Write-Tree {
    param([string]$Path, [string]$Prefix = '', [string[]]$SkipNames = @())
    if ($SkipNames.Count -eq 0) { $SkipNames = $skip }

    $items = @(Get-ChildItem -LiteralPath $Path -Force |
            Where-Object { $SkipNames -notcontains $_.Name } |
            Sort-Object @{Expression={ -not $_.PSIsContainer }}, Name)  # 目录在前、按名排序

    for ($i = 0; $i -lt $items.Count; $i++) {
        $it   = $items[$i]
        $last = ($i -eq $items.Count - 1)
        $Prefix + $(if ($last) {'└── '} else {'├── '}) + $it.Name + $(if ($it.PSIsContainer) {'\'})

        if ($it.PSIsContainer) {
            Write-Tree -Path $it.FullName `
                       -Prefix ($Prefix + $(if ($last) {'    '} else {'│   '})) `
                       -SkipNames $SkipNames
        }
    }
}

# 按你现有文档的样子分两段：Go 后端 + android
$body = @('## 文件结构', '', '```', 'video_library_go\')
$body += @(Write-Tree -Path $Root -SkipNames ($skip + 'android'))
$android = Join-Path $Root 'android'
if (Test-Path $android) {
    $body += @('', 'android\')
    $body += @(Write-Tree -Path $android -SkipNames $skip)
}
$body += @('```')

# 无 BOM UTF-8。PS 5.1 的 > / Out-File 会写 UTF-16 或带 BOM，别用
$utf8 = New-Object System.Text.UTF8Encoding($false)
$text = ($body -join "`n") + "`n"
[IO.File]::WriteAllText((Join-Path $Root $Out), $text, $utf8)

# 自动替换 README 里的结构块，不用每次手动圈选
if (-not $NoReadme) {
    $readme = Join-Path $Root 'README.md'
    $start, $end = '<!-- STRUCTURE:START -->', '<!-- STRUCTURE:END -->'
    $block = "$start`n" + ($body -join "`n") + "`n$end"
    $raw = if (Test-Path $readme) { [IO.File]::ReadAllText($readme, [Text.Encoding]::UTF8) } else { '' }
    $pattern = '(?s)<!-- STRUCTURE:START -->.*?<!-- STRUCTURE:END -->'

    if (-not $raw)              { $updated = $block + "`n" }
    elseif ($raw -match $pattern) {
        $updated = $raw -replace $pattern, $block.Replace('$','$$')  # 转义内容里的 $
    }
    else                        { $updated = $raw.TrimEnd() + "`n`n" + $block + "`n" }

    [IO.File]::WriteAllText($readme, $updated, $utf8)
}
Write-Host "已更新 $Out 与 README.md 中的结构块"