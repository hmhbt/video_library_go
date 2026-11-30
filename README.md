# Local Video Library

一个基于 **Go + SQLite** 的本地视频媒体库，包含 **Web 应用 + Android 应用**。无账号体系、无登录、无云端依赖，全部数据来自本地文件路径。自动扫描目录、解析 NFO，提供分类 / 系列 / 演员 / 搜索 / 在线播放 / 字幕 / 播放量统计；Web 端响应式，Android 端原生播放器，日志分级、启动分段可观测。

### 特点

- 纯 Go 实现、**CGO-free**：[`modernc.org/sqlite`](https://pkg.go.dev/modernc.org/sqlite) 是 SQLite C 实现的纯 Go 移植，进程内、零配置，运行时无需安装 SQLite 或 C 编译器 [citation:1]
- 并发扫描目录；启动期一次性预计算小写标题、首字母分组与全量有序快照，请求路径不再做排序或拼音转换
- 媒体文件由 `http.ServeFile` 直出，**原生支持 Range**（可拖动进度），不做在线转码
- 兼容 **Jellyfin** 目录结构：`movie.nfo` / `poster.*` / `fanart.*` / `extrafanart/` / `extra/` / 演员头像
- **字幕**：按「完整文件名 + 语言 + 可选标记」自动关联 `.srt` / `.vtt` / `.ass`，srt 自动转 WebVTT；Web 与 Android 均可切换字幕轨
- **A-Z 索引**：`0` / `A-Z` / `#` 共 28 档，中文按拼音归组，Web 右侧字母条与 Android 索引条同口径
- 响应式海报墙（`auto-fill` 自适应列数），标题完整显示不截断
- 播放量**持久化**统计（重启不丢），花絮 / 片花不计入
- 结构化日志分级（`debug` / `info` / `warn` / `error`），适配 systemd `journald`；带启动分段耗时与慢请求告警
- 不支持在线转码，建议使用浏览器 / ExoPlayer 原生可解的 **H.264** 视频

---

## 功能特性

### Web

- `config.yaml` 配置扫描目录、监听地址、数据库路径、静态资源路径、日志级别、分页默认值
- 首页：海报墙 + 关键词搜索 + 最近更新 / 名称排序 + 分页 + `0/A-Z/#` 字母筛选，筛选条件同步到 URL
- 三个总览页：**类型** / **系列** / **演员**，各自带 A-Z 索引；演员总览按首字母分组展示头像与作品数
- 详情页：fanart 背景、技术参数、演职人员、本片剧照、相似推荐、片花按钮，以及自定义播放器（进度 / 音量 / 全屏 / 键盘快捷键 / 字幕 CC）
- 类型标签可点击跳转到对应作品墙；演员头像可跳转到单人作品墙

### Android

- 首页搜索影片；**类型 / 系列 / 演员三个总览页搜索的是本维度名称**（类型出类型、系列出系列、演员出演员），本地全量过滤、不发网络请求
- 原生 Media3 / ExoPlayer 播放器：自定义控制栏、缓冲反馈、错误重试、横屏自动沉浸式全屏、退出自动回竖屏
- 字幕轨自动加载，可在「播放设置 → 字幕」里关闭或切换；花絮不挂字幕、不计播放量

### 搜索口径

| 位置 | 搜什么 | 结果 |
|---|---|---|
| 首页搜索框 | **影片标题** | 影片海报 |
| 类型总览搜索 | **类型名** | 类型条目 → 点进该类型作品墙 |
| 系列总览搜索 | **系列名** | 系列条目 → 点进该系列作品墙 |
| 演员总览搜索 | **演员名** | 演员条目 → 点进该演员作品墙 |

四个入口都是「名字连续子串、大小写不敏感」；中文/拼音、繁简互转**不命中**（保持纯子串语义，未引入拼音检索）。后端 `/api/genres?q=` `/api/series?q=` `/api/actors?q=` 提供同名能力，不带 `q` 时仍返回全量。

### 字幕

- 命名：`<视频完整文件名去扩展名>[.<语言代码>][.<标记>].<srt|vtt|ass>`
- `srt` 由后端转换为 WebVTT 输出（前端统一按 vtt 处理）；`vtt` 直出；`ass` 登记并直出，但**浏览器 `<track>` 与 Media3 均不原生支持，暂不挂到播放器**
- 无语言标记显示 `Undefined`；`.zh.default.*` 标记默认轨；没有 default 时自动选第一条
- 当前仅处理 **UTF-8 / UTF-8 BOM** 字幕，GBK / BIG5 会乱码（后续单独支持）

### 主要 API

| 端点 | 说明 |
|---|---|
| `GET /api/videos` | 影片列表：`q` / `letter` / `actor` / `sort` / `page` / `per_page` |
| `GET /api/videos/{baseName}` | 单片详情（含 `subtitles`、`play_count`） |
| `GET /api/genres` `/api/series` `/api/actors` | 三个总览，支持 `q`，返回 `group` 首字母 |
| `GET /api/genres/{name}` `/api/series/{name}` `/api/actors/{id}` | 对应作品墙 |
| `GET /subtitle/{baseName}/{index}` | 字幕轨内容 |
| `GET /video/` `/poster/` `/fanart/` `/extrafanart/` `/extra/` `/actor-thumb/` | 媒体与图片直出（支持 Range） |
| `POST /api/play/{baseName}` | 上报播放 |

---

## 播放量统计

- **统计口径**：设备维度。Web 前端用 Cookie 记录「每台设备对每个视频只计一次」，后端再叠加 **IP 冷却（10 分钟）** 防止被刷；Android 端走同一上报接口
- **不计入**：片花 / 花絮（播放器 `count=0`）
- **持久化**：计数写入 `play_stats` 表，该表**不在启动时的重建列表内**，重启服务、重新编译都不会丢
- **展示**：首页每张海报右上角显示 `▶ N`

---

## 系统要求

### 后端

- Go **1.20 或更高**（仅编译时需要；以项目 `go.mod` 为准）
- 无需 CGO、无需安装 SQLite（`modernc.org/sqlite` 为纯 Go 实现）[citation:1]
- 支持 Windows / Linux / macOS；交叉编译产物为静态二进制，Debian 13 上可直接运行
- ⚠️ 升级依赖时保持 `go.mod` 中 `modernc.org/libc` 的版本与 `modernc.org/sqlite` 自身 `go.mod` 一致，不要单独升级 libc（[官方说明](https://pkg.go.dev/modernc.org/sqlite)） [citation:1]

### Android

- Android Studio + JDK 17；Kotlin 2.0.21 + Compose
- `compileSdk 34` / `minSdk 26` / `targetSdk 34`
- Media3（ExoPlayer / ui / common）`1.3.1`、Retrofit + kotlinx-serialization、Coil、DataStore
- 服务器地址运行时在 App「设置」页填写，**必须 HTTPS**；`android/local.properties` 的 `SERVER_URL`
  仅是首次安装的兜底默认值：模拟器可填 `http://10.0.2.2:5000/`（NSC 已为该地址放行明文），
  真机 / 公网填 `https://域名:端口/`（如 `https://www.example.com:8000/`）。详见「多套部署 / 服务器地址」。

---

### 多套部署 / 服务器地址

- 一个 APK 可连任意多套部署：在 App「设置 → 服务器地址」填写，写入 DataStore 后立即生效；
  `android/local.properties` 的 `SERVER_URL` 只是**全新安装或清除数据后**的兜底默认值，改它不影响已安装的 App。
- **必须填 HTTPS**。App 的 `network_security_config.xml` 全局关闭明文（`cleartextTrafficPermitted="false"`），
  只给模拟器 `10.0.2.2` 开了例外。填 `http://192.168.1.10:5000/` 会被系统拦下并报
  `CLEARTEXT communication ... not permitted`，这不是后端没启动。
- **公网 / 标准 CA（Let's Encrypt 等）**：直接填 `https://域名:端口/`。换域名、换端口、证书续签、
  换一家正规 CA 都**不用重新编译** —— 系统信任的是 CA 根，NSC 里也没有写死任何业务域名。
- **内网自签 CA**：同样填 `https://...`，另需把**根 CA 证书**装进手机的「用户凭据」
  （App 已声明 `<certificates src="user" />`），代码零改动。
  ⚠️ 证书的 SAN 必须包含此处填写的主机名：域名访问写 `DNS:xxx`，IP 访问写 `IP:192.168.1.10`；
  只写 CN 会报 `Hostname ... was not verified`，换 NSC 也救不了。
- **建议内网也套一层 TLS**（自签即可），而不是给每个内网 IP 往 NSC 的 `<domain>` 里加明文例外 ——
  后者换一次 IP 就得改 XML 重新出包，把上面「零编译切换」的好处抵消掉。
- 同一时刻只连一套（DataStore 存单个地址），在设置页切换即可；「同时保存多个服务器」当前未实现。
- 服务端侧：换域名**不用**改后端；只有网关 IP 变了才改 `config.yaml` 的 `server.trusted_proxies`，
  改完重启服务即可，无需重编译。

## 安装与运行

### 开发模式

在项目根目录执行：

```bash
go run -buildvcs=false .
```

> 若报 `error obtaining VCS status`，必须加 `-buildvcs=false`（非 git 仓库目录常见）。

### 编译（Win）

```bash
go build -buildvcs=false -ldflags="-s -w" -o video_library_go .
```

### 交叉编译到 Linux和Android
```Android
Android构建，IDEA里双击ctrl执行: "gradle :app:assembleDebug"
产物: \video_library_go\android\app\build\outputs\apk\debug\app-debug.apk
```
```powershell
linux:
cd D:\video_library_go
$env:CGO_ENABLED = "0"
$env:GOOS = "linux"
$env:GOARCH = "amd64"        # 目标机器是 aarch64 时改成 arm64
go build -buildvcs=false -trimpath -ldflags="-s -w" -o video_library_go .
# 恢复本机环境
Remove-Item Env:CGO_ENABLED, Env:GOOS, Env:GOARCH -ErrorAction SilentlyContinue
产物: \video_library_go\video_library_go
```
> 项目使用纯 Go SQLite 驱动，`CGO_ENABLED=0` 即可，产物不依赖 glibc / 系统 sqlite3。
> 目标架构先在 Debian 上用 `uname -m` 确认。

### 部署到 Linux（systemd）

**必须一起带过去的三项**：

| 文件 | 说明 |
|---|---|
| 二进制 | 建议统一重命名为 `video_library_go` |
| `config.yaml` | 改成 Linux 绝对路径（见下） |
| `static/` 整个目录 | ⚠️ **最容易漏**：Bootstrap、占位图、favicon 是运行时从磁盘读的，漏了页面会散架 |

**不需要带** `templates/` —— `//go:embed templates/*.html` 已把模板编进二进制；带了也不会被读取。

```bash
sudo mkdir -p /opt/video_library_go
# 上传：video_library_go_linux_amd64 → /opt/video_library_go/video_library_go
#       config.yaml、static/ → /opt/video_library_go/
sudo chmod +x /opt/video_library_go/video_library_go
```

`config.yaml` 至少改这几处：

- `directories` → Debian 本地绝对路径，如 `/srv/video_library`
- `database.path` → `/opt/video_library_go/library.db`
- 静态资源路径（代码里是 `appConfig.Paths.Static`）→ 显式指向 `/opt/video_library_go/static`；字段名以项目 config 定义为准，systemd 下不要依赖相对路径
- 如配置了演员根目录，一并改成 Linux 路径

`User=www-data` 需要对**媒体目录有读权限**、对 `/opt/video_library_go` 有**写权限**（要生成 `library.db` 及 WAL 文件）。

systemd 单元：

```ini
# /etc/systemd/system/video_library_go.service
[Unit]
Description=Local Video Library Service
Wants=network-online.target
After=network.target network-online.target

[Service]
Type=simple
User=www-data
Group=www-data
WorkingDirectory=/srv/video_library_go
ExecStart=/srv/video_library_go/video_library_go -config /srv/video_library_go/config.yaml
Restart=on-failure
RestartSec=5
StandardOutput=journal
StandardError=journal
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
```

> 三处路径必须一致：文件名称、文件路径、`WorkingDirectory`、`ExecStart`。混用 `/srv/...` 与 `/opt/...`、或二进制名与 `ExecStart` 不一致，是启动失败和「播放量看起来归零」的最常见原因。

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now video_library_go
sudo systemctl status video_library_go
```

### 部署后自检（大库适用）

```bash
B=http://127.0.0.1:5000

# 1. 启动分段日志：扫描 / 关联索引 / DB+派生字段 / 预排序快照
journalctl -u video_library_go -n 60 --no-pager
#    应看到 "预排序快照构建完成，time=视频数量 name=视频数量" 与 "Total videos found: 视频数量"

# 2. 静态资源与模板
curl -s -o /dev/null -w "%{http_code}\n" "$B/static/css/bootstrap.min.css"
curl -s -o /dev/null -w "%{http_code}\n" "$B/static/noposter.jpg"

# 3. Linux 大小写敏感抽查（数量异常高说明文件名大小写不匹配）
curl -s "$B/api/videos?per_page=100" | jq '[.videos[] | select(.poster_path=="/static/noposter.jpg")] | length'
curl -s "$B/api/videos?per_page=100" | jq '[.videos[] | select(.title==.base_name)] | length'

# 4. 请求耗时：带 letter 的请求不应明显慢于不带 letter 的请求
for q in "?per_page=48&sort=time" "?per_page=48&sort=name" "?per_page=48&letter=G" "?per_page=48&page=50"; do
  echo "--- $q"; for i in 1 2 3; do curl -s -o /dev/null -w "  %{time_total}s\n" "$B/api/videos$q"; done
done

# 5. 常驻内存
grep -E 'VmRSS|VmHWM' /proc/$(pgrep -f video_library_go)/status
```

启动期一次性重建派生表，大库首次启动偏慢属预期，不要中途中断。若 `[api/videos] ... 慢请求` 频繁出现（阈值 50ms），再按日志里耗时最长的分段定位。

---

## 命令行参数

| 参数 | 说明 | 默认值 |
|------|------|--------|
| `-config` | 配置文件路径 | `config.yaml` |

示例：`./video_library_go -config /etc/video_library_go/config.yaml`

---

## 配置说明

编辑 `config.yaml`，示例：

```yaml
# 服务监听配置
server:
  host: "0.0.0.0"   # 0.0.0.0 = 所有网卡
  port: 5000

# 扫描目录列表（按部署系统写绝对路径；Linux 区分大小写）
directories:
  - "/srv/video_library"
  - "/mnt/media/movies"
  # - "E:\\媒体库(整理完成)"

# 数据库：绝对路径推荐，留空默认 library.db
database:
  # path: "library.db"          # 测试环境
  path: "/srv/video_library_go/library.db"

# ★ 静态资源：代码通过 appConfig.Paths.Static 读取（键名以项目 config 定义为准）。
#   Windows 开发用默认相对路径通常够用；systemd 部署必须显式指向
#   /srv/video_library_go/static，否则 Bootstrap / 占位图 / favicon 全部 404。
#   演员根目录同理（appConfig.Paths.ActorRoot），留空则跳过统一演员目录分支。

# 日志：debug / info / warn / error
log:
  level: "info"

# API 默认参数
api:
  default_per_page: 100
  max_per_page: 500
```

---

## 文件结构
```
video_library_go\
├── main.go                  # 核心：VideoInfo 等数据模型、并发目录扫描、NFO 解析、图片/剧照/花絮关联。派生字段预构建、静态文件服务、/api/videos 列表、全部路由注册与启动入口
├── db.go                    # SQLite 连接（WAL、SetMaxOpenConns(1)）、createSchema 建表/重建、库路径取自配置
├── config.go                # config.yaml 解析 + 默认值 + 校验；appConfig 全局、Addr()、API/Paths/Log 等配置段
├── config.yaml              # win下部署 主配置文件（由 -config 指定，默认 config.yaml）：扫描目录、库路径、端口、日志级别、分页参数
├──config.yaml.debian        # Linux下部署主配置文件
├── logger.go                # debug/info/warn/error 分级日志 + SetLogLevel（适配 systemd journald）
├── search.go                # 三总览 API 共用的名字子串过滤 matchNameQuery（空 q 返回全量；首页影片搜索不在此文件）
├── subtitles.go             # 外挂字幕命名解析、稀疏目录关联、srt→vtt 转换与 /subtitle/ 直出；挂轨在前端模板/安卓播放器
├── snapshots.go             # 启动期全量有序指针快照（time/name 两份）+ 与旧排序一致的比较器；供 /api/videos 免 sort.Slice 过滤分页
├── actors.go                # 演员 HTML handler + 演员索引/查询 + firstLetterGroup（0/A-Z/#，中文按拼音，三总览共用）
├── genres.go                # 类型 HTML handler + queryAllGenres / queryVideosByGenre
├── series.go                # 系列 HTML handler + buildSeriesIndex（从 NFO <num> 前缀）+ 系列查询
├── stats.go                 # 播放计数：后端 IP 冷却去重 + play_stats 读写（前端 Cookie 去重在模板 JS）
├── api_video.go             # 视频详情 JSON API /api/videos/{bn}（值拷贝 + play_count；列表接口在 main.go）
├── api_actors.go            # 演员 JSON API：总览 /api/actors（带 q 名字过滤）+ 详情 /api/actors/{id}
├── api_genres.go            # 类型 JSON API：总览 /api/genres + 详情 /api/genres/{name}；含共用 writeJSON
├── api_series.go            # 系列 JSON API：总览 /api/series + 详情 /api/series/{name}
├── go.mod                   # Go 模块与依赖（modernc.org/sqlite 纯 Go 驱动、go-pinyin 等）
├── go.sum                   # 依赖校验和
├── templates\               # HTML 模板（//go:embed 编译进二进制，部署无需单独拷贝）
│   ├── index.html           # 网站首页（海报墙、搜索、排序、A-Z 字母条、播放弹窗）
│   ├── detail.html          # 视频详情页 + 内嵌播放器（字幕 <track>、CC 切换、字号/上移、花絮、剧照、演职人员、相似推荐）
│   ├── actor.html           # 单个演员作品墙
│   ├── actors.html          # 演员总览（按首字母分组，横向锚点）
│   ├── series.html          # 单个系列详情页（该系列下所有作品海报墙）
│   ├── serieslist.html      # 系列分类总览（按系列分组，16:9 卡片展示封面 + 作品数）
│   ├── genres.html          # 类型分类总览（A-Z 过滤）
│   └── genre.html           # 单个类型作品墙
│   # 注：三个总览页均无搜索框；搜索只在首页（影片）与 Android 三总览页（本维度名字）
├── static\                  # 静态资源（运行时从磁盘读、非 embed；部署必须随二进制一起带）
│   ├── css\
│   │   └── bootstrap.min.css
│   ├── js\
│   │   └── bootstrap.bundle.min.js   # 含 Popper
│   ├── favicon.ico          # 网站图标（ICO）
│   ├── favicon.png          # 网站图标（PNG）
│   ├── nofanart.jpg         # 无背景图时的占位图
│   └── noposter.jpg         # 无海报时的占位图
├── actors\                  # 演员头像/封面目录（请依据格式写入）
│   └── 替换为实际演员名称\
│       └── folder.jpg       # 统一目录兜底只认 folder.jpg/folder.png；若实际为 .webp，需 NFO <thumb> 或同目录「演员名.webp」命中
├── .gitattributes           # Git 属性（换行符 / 二进制文件规则）
├── .gitignore               # 忽略 db、exe、WAL、构建产物等
├── CHANGELOG.md             # 版本更新日志
├── README.md
├── run.ps1                  # 本地启动脚本（go run -buildvcs=false .）
├── gen-structure.ps1        # 生成本结构树并同步到 README 的结构块
├── library.db               # 主 SQLite 数据库（路径由 database.path 决定，首次运行生成；启动时 actors/genres 等表重建，play_stats 保留）
├── library.db-shm           # WAL 共享内存文件（运行时自动生成）
├── library.db-wal           # WAL 预写日志（运行时自动生成）
└── video_library_go.exe     # Go 编译产物（本地运行用）
```

```
android\                                        # Android 客户端（Compose + Media3，独立 Gradle 工程）
├── app\
│   ├── build.gradle.kts                        # 依赖与版本：Compose BOM 2024.12.01 / Kotlin 2.0.21 / Media3 1.3.1 / Retrofit + kotlinx-serialization
│   └── src\main\
│       ├── AndroidManifest.xml                 # INTERNET 权限 + 明文 HTTP 许可（调试地址是 http，不加连不上后端）
│       ├── java\com\example\videolibrary\
│       │   ├── MainActivity.kt                 # 单 Activity 承载全部 Compose 页（横屏锁作用于此，退出播放器须还原）
│       │   ├── VideoLibraryApp.kt
│       │   ├── data\
│       │   │   ├── api\
│       │   │   │   ├── ApiService.kt          # Retrofit 接口：/api/videos、/api/{genres,series,actors}、/api/play
│       │   │   │   ├── ApiClient.kt          # OkHttp + kotlinx-serialization（ignoreUnknownKeys=true），按 DataStore 的 serverUrl 重建
│       │   │   │   └── models\
│       │   │   │       ├── VideoDto.kt        # @SerialName 映射后端 VideoInfo；subtitles 字段（字幕经此进缓存）
│       │   │   │       ├── SubtitleDto.kt     # 字幕轨 DTO（url/label/language/format/default）
│       │   │   │       └── ...                # 其余 DTO：ActorDto / ActorInfoDto / GenreDto / SeriesDto / CategoryDetailDto / VideoListResponse（略）
│       │   │   └── repository\
│       │   │       ├── VideoRepository.kt     # 列表/搜索/演员作品；详情优先查缓存，未命中才请求 /api/videos/{bn}
│       │   │       ├── VideoCache.kt          # 全局 DTO 缓存（只存实际拉过的分页，非后端全量）
│       │   │       ├── ConfigRepository.kt    # DataStore 存 server_url（BuildConfig.DEFAULT_SERVER_URL 兜底）
│       │   │       ├── PlayStatsRepository.kt # 上报播放 +1（花絮不计）
│       │   │       └── ...                    # ActorRepository / CategoryRepository（略）
│       │   ├── ui\
│       │   │   ├── navigation\NavGraph.kt     # 全部路由（Home / Detail / Player / Genres / Series / Actors / Settings）
│       │   │   ├── home\HomeScreen.kt         # 首页：海报墙 + InlineSearchHost 搜影片（唯一走网络的搜索）
│       │   │   ├── category\CategoryScreen.kt # 类型/系列总览：本地 contains 过滤 + A-Z 索引，placeholder 按 kind 分
│       │   │   ├── actor\
│       │   │   │   ├── ActorListScreen.kt     # 演员总览：本地过滤 + 首字母分组头 + A-Z 索引
│       │   │   │   └── ActorScreen.kt         # 单个演员作品墙
│       │   │   ├── components\
│       │   │   │   ├── InlineNameSearchBar.kt # 三总览共用输入栏（placeholderText，回车提交）
│       │   │   │   ├── InlineSearchHost.kt    # 主页搜影片专用（结果出 VideoGrid，保留不动）
│       │   │   │   ├── AlphabetIndexBar.kt    # 右侧 0/A-Z/# 索引条
│       │   │   │   └── VideoGrid.kt           # 海报网格 / 卡片
│       │   │   ├── detail\DetailScreen.kt     # 详情页（含花絮按钮）
│       │   │   ├── player\
│       │   │   │   ├── PlayerViewModel.kt     # ★ LoadControl 50/50/2.5/2、SubtitleConfiguration、轨切换、花絮隔离
│       │   │   │   ├── PlayerScreen.kt        # ★ 横屏沉浸全屏 + 退出回竖屏 / 还原系统栏与窗口底色、缓冲与错误态
│       │   │   │   ├── PlayerControls.kt      # 自绘控制栏（播放 / 快退快进 / 进度 / 齿轮 / 旋转）
│       │   │   │   └── PlayerSettings.kt      # 画面比例 + 字幕轨切换（横屏 Dialog / 竖屏 BottomSheet）
│       │   │   ├── search\InlineSearchViewModel.kt  # 主页搜索 VM（SearchScreen 保留但本轮未动）
│       │   │   └── settings\SettingsScreen.kt # 服务器地址设置
│       │   └── ...                             # ui/theme（Color/Theme/Type）、util/Constants、LoadingIndicator/PosterCard：模板与通用组件，略
│       └── res\
│           ├── xml\network_security_config.xml # 允许 cleartext HTTP（模拟器/局域网 http 必需；改 https 后才可收紧）
│           ├── values\themes.xml               # 窗口主题（横屏白边由 PlayerScreen 局部压黑兜底，此处不改）
│           └── drawable\                      # 播放器控件图标集合（略）；layout\ 为空、colors/strings 为模板（略）
├── local.properties                           # SERVER_URL
├── build.gradle.kts                           # 根构建脚本（插件版本声明）
├── settings.gradle.kts                        # 模块 / 仓库设置
├── gradle.properties                          # Gradle / JVM 参数
├── gradle\wrapper\                            # Gradle Wrapper（自动生成）
├── .kotlin\                                   # Kotlin daemon 缓存（errors/sessions），应被 .gitignore 忽略，略
└── app\src\test\、proguard-rules.pro           # 模板单测 / 混淆规则，略
```

---

## 期望的文件命名格式

兼容 Jellyfin 目录格式，视频与附属文件放在**同一目录**（或约定的子目录）：

- 视频：`Movie (2024).mkv` / `XXX-000.mp4`
- NFO：`movie.nfo` **优先**；不存在时回退 `视频同名.nfo`；其余任意名字的 `.nfo` 一律忽略（备份 / 刮削器残留不参与）
- 海报：`poster.jpg|webp|png`（也认 `folder.*` / `cover.*` / `default.*` / `movie.*`），或 `视频同名.jpg|png|webp`
- 背景图：`fanart.jpg|webp|png`（也认 `backdrop.*` / `background.*` / `art.*`）
- 剧照：`extrafanart/` 子目录下的图片
- 片花：`extra/ABC-000.mp4` —— 整棵 `extra/` 子树不生成独立影片条目、不计播放量
- 演员头像：`视频同目录/演员名称.jpg|webp|png`，或 `actor_root/actors/演员名称/folder.jpg|png`（Linux 下用 `/`）

**字幕**用「视频完整文件名（不含扩展名）+ 语言代码 + 可选标记 + 扩展名」：
例如：
```
Movie (2024).mkv
├── Movie (2024).srt                  # 无语言标记 → Undefined
├── Movie (2024).zh.srt               # 中文
├── Movie (2024).zh-Hans.ass          # 简体中文（ass 暂不挂播放器）
├── Movie (2024).zh-Hant.vtt          # 繁体中文
├── Movie (2024).en.srt               # 英文
├── Movie (2024).ja.vtt               # 日文
└── Movie (2024).zh.default.ass       # 中文且默认启用
```

无字幕时接口返回 `"subtitles": []`，`/subtitle/{bn}/0` 返回 404。

> ⚠️ **Linux 大小写敏感**：海报 / 背景图的候选名、 `movie.nfo`、`.nfo` 后缀在代码里是固定小写。Windows 上 `Poster.JPG` / `MOVIE.NFO` 能命中，迁到 Debian 后会漏图或退化成番号标题。建议把文件名统一成候选名的小写形式。字幕扩展名判断已做 `ToLower`，不受影响。

---

## 数据库

- 文件：`library.db`（首次运行自动生成，SQLite **WAL 模式**），路径由 `config.yaml` 的 `database.path` 控制
- 主要表：
  - `series` / `video_series`：系列及其与作品的关联（系列名从 NFO `<num>` 前缀提取）
  - `actors` / `video_actors`：演员及其与作品的关联
  - `genres` / `video_genres`：类型及其与作品的关联
  - `play_stats`：**播放次数（持久化，重启不清理）**
- 启动时派生索引表会从文件系统**重建**，只有 `play_stats` 完整保留
- 备份建议（WAL 下请勿只拷贝 `library.db` 或单独删除 `-wal` / `-shm`）：

```bash
sqlite3 library.db "VACUUM INTO 'library_backup.db'"
```

> 运行时不需要 sqlite3；备份机上装 CLI 即可，或停机后连 `library.db` + `-wal` + `-shm` 一起拷贝。

---

## 日志

- 分级：`debug`（调试）/ `info`（启动、扫描统计）/ `warn`（可恢复异常、慢请求）/ `error`（渲染失败、查询失败）
- 启动时分段打印耗时：`扫描目录` → `关联/索引` → `DB+派生字段` → `预排序快照`，便于判断大库瓶颈在哪一段
- `/api/videos` 单次超过 **50ms** 会打 `慢请求` warn，附带 `q` / `letter` / `page`
- 通过 `config.yaml` 的 `log.level` 控制；生产环境推荐 `info` 或 `warn`
- systemd 实时日志：

```bash
journalctl -u video_library_go -f
```

---

## 常见问题

**1. `error obtaining VCS status: exit status 128`**
项目目录不是 git 仓库导致，编译 / 运行时加 `-buildvcs=false`：

```bash
go build -buildvcs=false .
go run -buildvcs=false .
```

**2. 播放视频报错 / 浏览器提示不支持**
不支持在线转码，`/video/` 是原片直出。检查视频编码是否为浏览器 / ExoPlayer 原生可解的 H.264；容器与音轨异常也会导致播放失败。

**3. 演员头像路径**
`视频同目录/演员名称.jpg|webp|png`，或 `actor_root/actors/演员名称/folder.jpg|png`；NFO 里的 `<thumb>` / `<thumbpath>` 优先级更高。

**4. 重启后播放量归零**
检查三件事：① 是否真的用了新编译的二进制；② `WorkingDirectory` / `ExecStart` / 配置文件三处路径是否一致；③ `library.db` 是否是同一个文件。`play_stats` 已持久化，正常不会归零。

**5. `flag provided but not defined: -addr`**
旧版使用 `-addr`，现已改为 `-config` 指定配置文件路径，更新 service 或启动命令即可。

**6. 部署后页面样式全丢、图片 404**
`static/` 没带过去，或静态资源配置没指向 `/opt/video_library_go/static`。`templates/` 不需要带，已嵌进二进制。

**7. systemd 起不来 / 服务反复重启**
多半是文件放在 `/srv/...` 而 service 写了 `/opt/...`，或编译产物名 `video_library_go_linux_amd64` 与 `ExecStart` 里的 `video_library_go` 不一致；另外确认 `www-data` 对媒体目录可读、对程序目录可写。

**8. Linux 上大量影片没海报、标题变成番号、演员为空**
大小写敏感。把 `poster.jpg` / `fanart.jpg` / `movie.nfo` / 同名 `.nfo` 统一成小写候选名；`title == base_name` 通常意味着 NFO 没读到。

**9. 字幕不显示**
网页端点开播放器后用 **CC** 按钮切换；Android 在「播放设置 → 字幕」切换。无 `default` 标记时自动选第一条。`.ass` 目前只登记不挂轨；花絮不带字幕。

**10. 字幕中文乱码**
当前只处理 UTF-8 / UTF-8 BOM 的 srt / vtt；GBK / BIG5 需要先转码成 UTF-8（后续版本支持）。

**11. Android 模拟器拖动进度后卡顿，或出现 `MediaCodecAudioRenderer error`**
播放器缓冲水位是 `50s / 50s / 2.5s / 2s`（min / max / 起播 / seek 后恢复）。不要再把前两项压小，否则连续 seek 会让音频断供；真机硬解一般不复现该报错。

**12. 1.5w 部库启动慢**
看 `[启动]` 四段耗时定位：`扫描目录` 长 → 文件探测 I/O；`DB+派生字段` 长 → 派生表每次重建（当前设计如此）；`预排序快照` 只在启动跑一次，不进请求路径。

---

## 更新日志

版本历史与变更记录请见 [CHANGELOG.md](./CHANGELOG.md)（建议随版本迭代维护）。
