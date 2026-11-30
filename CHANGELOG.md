# 更新日志
本项目的所有版本变更记录。格式参考 [Keep a Changelog](https://keepachangelog.com/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

## [1.0.0] - 2026-08-28
第一个正式版本。新增分类浏览、播放量统计，并完成日志精简与多项 UI / 稳定性修复。

### 新增
- **播放量统计**
    - 首页每张海报右上角显示 `▶ N`（N = 观看过的设备数）
    - 前端 Cookie 记录"每台设备对每个视频只计一次"，后端叠加 **IP 冷却（5 分钟）** 防止刷量
    - 计数持久化到 `play_stats` 表，**重启服务 / 重新编译都不丢数据**
- **类型(genres)分类浏览**
    - 分类总览页 `/genres/`：展示所有类别卡片（fanart 背景 + 作品数）
    - 单个类型作品墙 `/genre/{类别名}`：列出该类别下的全部作品
    - 详情页 `genre` 标签改为可点击，直接跳转到对应分类页
- **播放统计模块** `stats.go`：封装 `incrementPlayCount`、`clientIP` 与 IP 冷却逻辑
- **systemd 部署支持**：提供 Debian service 配置，日志接入 `journald`
- **网站图标** `static/favicon.ico`，消除 `/favicon.ico` 404

### 优化
- **海报墙响应式**：网格改用 `repeat(auto-fill, minmax(150px, 1fr))`，随浏览器宽度**平滑增减列数**，移除原有的固定列数与 `@media` 跳档
- **海报标题完整显示**：移除 `-webkit-line-clamp` 截断，标题自适应撑开，长标题不再被省略
- **海报比例统一**：`.video-thumbnail` 锁定 `aspect-ratio: 378 / 538`，随列宽缩放
- **导航栏暗色统一**：主标题、视频总数、搜索框、排序下拉框、分类筛选按钮统一为半透明暗色主题，融入黑底，hover 为暗粉色 `#C11C84`
- **分类筛选按钮**：从 Bootstrap `btn-outline-light` 改为自定义暗色药丸按钮，并与搜索栏拉开间距
- **日志精简**
    - 删除所有 DEBUG 诊断日志（相似视频、NFO 解析、模板列表等）
    - 移除 `scanDirectory` 中逐文件的 "Found video/image" 日志
    - `logRequest` 中间件改为**仅记录 4xx / 5xx 错误请求**，正常访问完全静默
- **README 重写**：补充编译/运行、配置说明、数据库章节、systemd 部署、日志说明与常见问题 FAQ

### 修复
- `genre.html` 误用 `genres.html` 的数据字段（`.Genres` / `.Link` / `.Fanart`），导致模板渲染报错 → 改用正确的 `.Videos` / `.DetailPath` / `.PosterPath` / `.Title`
- 类别卡片文字被 Bootstrap `<a>` 链接默认样式染成**蓝色** → 显式声明 `color`，覆盖 Bootstrap
- 海报图 `aspect-ratio` 未生效导致无法自适应 → 将比例移到外层块级容器，并确保不声明 `height`
- 卡片标题下方出现多余**蓝线** → 清除 `border-bottom` 与链接下划线
- `/favicon.ico` 404 刷日志 → 补充图标文件并在各模板 `<head>` 添加 `<link rel="icon">`
- 多处 Go **未处理错误**警告（`json.NewEncoder().Encode`、`file.Close`、`db.Exec`、`parseNFO` 返回值等）
- `play_stats` 被 `createSchema()` 每次启动 DROP 导致播放量清零 → 移出清理列表，改用 `CREATE TABLE IF NOT EXISTS` 持久化

### 数据库变更
- 新增表 `play_stats(video_basename PRIMARY KEY, play_count, last_played)`
- 该表**不在启动清理列表**内（`actors` / `genres` 相关表仍每次重建），因此播放数据可跨重启保留
- 备份建议：`sqlite3 library.db "VACUUM INTO 'library_backup.db'"`（WAL 模式下勿单独拷贝或删除 `-wal` / `-shm`）

## 版本说明
- 首个正式版基于重构后的 Go 单体架构（`main.go` + `db.go` + `actors.go` + `genres.go` + `stats.go`）
- 使用 `modernc.org/sqlite`，**纯 Go、无 CGO**，交叉编译友好
- 最低 Go 版本：1.20

## [1.1.0] - 2026-09-01
### 修复
#### main.go
- 整体代码全部重构
- 修复数据库死锁和锁序反转
- DB查询修复
- 字典序修复
- 全量深拷贝改指针修复
- 新增预计算
- 修复翻页会重复/漏条目问题
- 剧照linkExtrafanart 的 infos 归属确定

#### index.html
- 修复返回跳转只能回首页问题
- 更新css样式界面更美观
- 新增右侧按字母筛选
- 修复分页逻辑bug
- 修复筛选搜索显示bug
- 新增小屏适配

#### actors.go
- 新增后端演员作品页分页逻辑

#### actor.html
- 修复跳转失败问题
- 更新css样式界面更美观
- 新增前端演员作品页分页样式
- 新增小屏适配

## [1.1.0] - 2026-10-01
### 新增
#### series.go
- 系列(series) handler + 系列前缀索引建立/查询
#### logger.go
- 结构化日志分级（debug/info/warn/error）
#### config.go
- 配置加载（config.yaml 解析 + 默认值 + 校验）
#### config.yaml
- 主配置文件（替代 dir.conf）
#### series.html
- 单个系列详情页（该系列下所有作品海报墙）
#### serieslist.html
- 系列分类总览页（按系列分组，16:9 卡片展示封面+作品数）

### 修改
#### index.html
- 新增serieslist.html入口按钮
#### main.go 
- 适配以上新增的文件内容
#### db.go
- 适配以上新增的文件内容
#### dir.conf
- 已废弃，保留仅作 fallback 兼容
#### go.mod
- 新增go依赖(gopkg.in/yaml.v3),用于适配新增的config.yaml
#### genres.go
- 适配以上新增的文件内容,原来用 LastInsertId → 改为 RETURNING id，防止被前面任何表的 INSERT 污染

## [1.2.0] - 2026-11-14
### 新增
- 安卓端apk安装包
- 支持字幕文件
- 支持extra文件夹，用于片花

### 修改
- 适配了安卓端
- 优化大库启动和读取
- 优化了搜索功能