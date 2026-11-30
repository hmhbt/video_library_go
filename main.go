package main

import (
	"embed"
	"encoding/json"
	"encoding/xml"
	"flag"
	"fmt"
	"html/template"
	"io/fs"
	"log"
	"mime"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"

	_ "modernc.org/sqlite"
)

type ActorInfo struct {
	ID        int64  `json:"id"`
	Name      string `json:"name"`
	Role      string `json:"role"`
	Thumb     string `json:"thumb,omitempty"` // URL路径（输出到JSON/模板）
	ThumbPath string `json:"-"`               // 本地实际路径（不输出）
	ThumbHint string `json:"-"`               // ★ NFO <thumb> 原始值，供目录探测兜底
}

// ExtraVideo 片花：不独立入库，只挂在主片名下
type ExtraVideo struct {
	Title string `json:"title"`
	URL   string `json:"url"`
	Path  string `json:"-"` // 本地绝对路径，绝不输出到 JSON / 模板
}

// VideoInfo 存储视频信息
type VideoInfo struct {
	Title            string          `json:"title"`
	BaseName         string          `json:"base_name"`             // 视频原始baseName，用于详情页路由
	VideoPath        string          `json:"video_path"`            // URL路径
	PosterPath       string          `json:"poster_path"`           // URL路径
	FanartPath       string          `json:"fanart_path,omitempty"` // 新增：背景图 URL
	FilePath         string          `json:"-"`                     // 视频文件的实际路径
	ImagePath        string          `json:"-"`                     // 海报图片的实际路径，不输出到JSON
	FanartImagePath  string          `json:"-"`                     // 新增：背景图实际路径
	NfoPath          string          `json:"-"`
	Plot             string          `json:"plot"`    // 影片简介
	Actors           string          `json:"actors"`  // 演员列表（多个用顿号分隔）
	Runtime          string          `json:"runtime"` // 时长（分钟）
	Mpaa             string          `json:"mpaa"`    // 分级
	Year             string          `json:"year"`
	Premiered        string          `json:"premiered"`             // 上映日期
	Country          string          `json:"country"`               // 国家/地区
	Tag              string          `json:"tag"`                   // 标签（多个用顿号分隔）
	Genre            string          `json:"genre"`                 // 类型（多个用顿号分隔）
	Genres           []string        `json:"-"`                     // 拆分后的类型列表
	Num              string          `json:"num,omitempty"`         // NFO 里的 <num> 标签
	SeriesHint       string          `json:"-"`                     // 系列归类：label>publisher>studio>maker
	Extrafanart      []string        `json:"extrafanart,omitempty"` // 剧照 URL 列表（输出到JSON，供前端渲染）
	ExtrafanartPaths []string        `json:"-"`                     // 剧照实际文件路径（不输出，仅供后端serve）
	Extras           []ExtraVideo    `json:"extras,omitempty"`      // 附加视频（花絮/片花）
	Subtitles        []SubtitleTrack `json:"subtitles"`             // 字幕轨；无字幕为 []
	ActorInfos       []ActorInfo     `json:"actor_infos,omitempty"` // 结构化演员列表
	Director         string          `json:"director"`              // 导演
	Container        string          `json:"container"`             // 容器格式信息
	FileSize         string          `json:"fileSize"`              // 文件大小
	SimilarVideos    []SimilarVideo  `json:"-"`                     // 相似内容
	ModTime          time.Time       `json:"-"`                     // 文件修改时间
	PlayCount        int             `json:"play_count"`            //新增计数接口
	TitleLower       string          `json:"-"`                     // 预计算的小写标题
	BaseNameLower    string          `json:"-"`                     // 预计算的小写 BaseName
	LetterGroup      string          `json:"-"`                     // ★ 预计算的首字母分组（0 / A-Z / #），替代每请求 go-pinyin
}

var tmpl *template.Template

// 全局变量
var (
	videoData = make(map[string]*VideoInfo)
	dataLock  sync.RWMutex

	videoByBaseName map[string]*VideoInfo
	vbnLock         sync.RWMutex

	// 目录 → 该目录下视频条目列表（用于 O(1) 关联）
	dirIndex   map[string][]*VideoInfo
	dirIndexMu sync.RWMutex

	// 支持的文件扩展名
	videoExtensions = map[string]bool{
		".mp4": true, ".mkv": true, ".avi": true,
		".mov": true, ".wmv": true, ".flv": true,
		".webm": true,
	}
	imageExtensions = map[string]bool{
		".jpg": true, ".jpeg": true, ".png": true,
		".gif": true, ".webp": true,
	}
	// 正则预编译（只编译一次）
	rePl     = regexp.MustCompile(`(?i)pl$`)
	reDotHD  = regexp.MustCompile(`(?i)\.(?:fhd|hd)$`)
	reDashHD = regexp.MustCompile(`(?i)-(?:fhd|hd)$`)

	// 待关联的剧照缓存
	pendingFanart   = make(map[string][]string) // videoDir → 剧照路径
	pendingFanartMu sync.Mutex
	// 待关联的 extra 附加视频（花絮/片花/预告），只收集不入库
	pendingExtras   = make(map[string][]string) // 主片目录 → 视频路径
	pendingExtrasMu sync.Mutex
)

// 显式注册图片/视频 MIME，避免精简 Linux 容器里缺 /etc/mime.types 时;webp 掉成 octet-stream、.mp4 被 <video> 拒绝播放
func init() {
	// 图片
	_ = mime.AddExtensionType(".webp", "image/webp")
	_ = mime.AddExtensionType(".jpg", "image/jpeg")
	_ = mime.AddExtensionType(".jpeg", "image/jpeg")
	_ = mime.AddExtensionType(".png", "image/png")
	_ = mime.AddExtensionType(".gif", "image/gif")
	_ = mime.AddExtensionType(".ico", "image/x-icon")
	// 视频
	_ = mime.AddExtensionType(".mp4", "video/mp4")
	_ = mime.AddExtensionType(".mkv", "video/x-matroska")
	_ = mime.AddExtensionType(".webm", "video/webm")
	_ = mime.AddExtensionType(".avi", "video/x-msvideo")
	_ = mime.AddExtensionType(".mov", "video/quicktime")
	_ = mime.AddExtensionType(".wmv", "video/x-ms-wmv")
	_ = mime.AddExtensionType(".flv", "video/x-flv")
}

// 扫描目录
func scanDirectory(dir string, wg *sync.WaitGroup) {
	defer wg.Done()

	err := filepath.Walk(dir, func(path string, info fs.FileInfo, err error) error {
		if err != nil {
			warnf("Error accessing path %q: %v", path, err)
			return nil
		}
		// extra 目录：先收集里面的视频，再跳过整棵子树（绝不创建 VideoInfo）
		if info.IsDir() && strings.EqualFold(info.Name(), "extra") {
			collectExtras(path)
			return filepath.SkipDir
		}
		if !info.IsDir() {
			processFile(path, info.Name())
		}
		return nil
	})

	if err != nil {
		errorf("Error walking directory %q: %v", dir, err)
	}
}

// ★ 只收集 extra/ 下的视频路径，不解析 NFO、不建 VideoInfo。
//
//	mainDir = extra 的父目录，正好等于 dirIndex 的 key（filepath.Dir(info.FilePath)）。
func collectExtras(extraDir string) {
	mainDir := filepath.Dir(extraDir)
	var vids []string
	_ = filepath.Walk(extraDir, func(p string, info fs.FileInfo, err error) error {
		if err != nil || info.IsDir() {
			return nil
		}
		if videoExtensions[strings.ToLower(filepath.Ext(info.Name()))] {
			vids = append(vids, p)
		}
		return nil
	})
	if len(vids) == 0 {
		return
	}
	sort.Strings(vids) // 确定序，重启不漂移
	pendingExtrasMu.Lock()
	pendingExtras[mainDir] = append(pendingExtras[mainDir], vids...)
	pendingExtrasMu.Unlock()
}

// 处理单个文件
func processFile(path, name string) {
	ext := strings.ToLower(filepath.Ext(name))
	// ★ 跨平台兜底：文件直接躺在 extra/ 目录下（花絮、片花、预告）一律跳过。
	//   extra/ 里再有子目录的情况由 scanDirectory 的 SkipDir 负责，这里不用逐段扫，
	//   避免上层路径恰好含 extra 时误杀正式视频。
	if strings.EqualFold(filepath.Base(filepath.Dir(path)), "extra") {
		return
	}
	// 允许视频、图片、nfo通过过滤，其他文件直接返回
	isVideo := videoExtensions[ext]
	isImage := imageExtensions[ext]
	isNFO := strings.EqualFold(ext, ".nfo") // 不区分大小写识别.nfo/.NFO
	isSubtitle := subtitleExtensions[ext]   // ★ 新增
	if !isVideo && !isImage && !isNFO && !isSubtitle {

		return
	}
	baseName := getBaseName(name)
	dir := filepath.Dir(path)

	// 识别 extrafanart 目录下的剧照图片，关联到父目录的视频
	if isImage && strings.EqualFold(filepath.Base(dir), "extrafanart") {
		vd := filepath.Dir(dir)
		pendingFanartMu.Lock()
		pendingFanart[vd] = append(pendingFanart[vd], path)
		pendingFanartMu.Unlock()
		return
	}
	// ★ 字幕：只登记文件名，不建 VideoInfo、不解析、不入库
	if isSubtitle {
		pendingSubtitlesMu.Lock()
		pendingSubtitles[dir] = append(pendingSubtitles[dir], name)
		pendingSubtitlesMu.Unlock()
		return
	}

	// 视频分支：先解析nfo，再创建/更新视频条目
	if isVideo {
		// ★ 元数据唯一入口：有 movie.nfo 就用它；没有才回退番号同名 .nfo。
		//   其余任意名字的 .nfo（备份/刮削器残留）一律不参与。
		movieNfoPath := filepath.Join(dir, "movie.nfo")
		sameNameNfoPath := filepath.Join(dir, baseName+".nfo")

		var nfoPath string
		if _, err := os.Stat(movieNfoPath); err == nil {
			nfoPath = movieNfoPath
		} else if _, err := os.Stat(sameNameNfoPath); err == nil {
			nfoPath = sameNameNfoPath
		}

		var (
			title, plot, runtime, mpaa, year, premiered, country, tags, genres, num, actors, seriesHint, director string
			actorInfos                                                                                            []ActorInfo
		)
		if nfoPath != "" {
			title, plot, runtime, mpaa, year, premiered, country, tags, genres, num, actors, seriesHint, actorInfos, director, _ = parseNFO(nfoPath)
		}

		posterReal, fanartReal := findImagesInDir(dir, baseName)

		// ★ 容器格式 + 文件大小 + ModTime（I/O，在锁外）
		container := strings.ToUpper(strings.TrimPrefix(ext, "."))
		var fileSize string
		var modTime time.Time
		if stat, err := os.Stat(path); err == nil {
			size := stat.Size()
			if size >= 1024*1024*1024 {
				fileSize = fmt.Sprintf("%.2f GB", float64(size)/1073741824)
			} else {
				fileSize = fmt.Sprintf("%.2f MB", float64(size)/1048576)
			}
			modTime = stat.ModTime()
		}

		// ★ 临界区：只做 map 写入，极短
		dataLock.Lock()
		info, exists := videoData[path]
		if !exists {
			info = &VideoInfo{
				Title:     baseName,
				BaseName:  baseName,
				VideoPath: fmt.Sprintf("/video/%s", url.PathEscape(baseName)),
				FilePath:  path,
			}
			videoData[path] = info
		}

		if nfoPath != "" && info.NfoPath == "" {
			if title != "" {
				info.Title = title
			}
			info.Plot = plot
			info.Runtime = runtime
			info.Mpaa = mpaa
			info.Year = year
			info.Premiered = premiered
			info.Country = country
			info.Tag = tags
			info.Genre = genres
			info.Actors = actors
			info.ActorInfos = actorInfos
			info.Director = director
			info.Num = num
			info.SeriesHint = seriesHint
			info.NfoPath = nfoPath
		}

		if posterReal != "" {
			info.PosterPath = fmt.Sprintf("/poster/%s", url.PathEscape(baseName))
			info.ImagePath = posterReal
		} else {
			// ★ 兜底：没有 poster 用占位图
			info.PosterPath = "/static/noposter.jpg"
		}
		if fanartReal != "" {
			info.FanartPath = fmt.Sprintf("/fanart/%s", url.PathEscape(baseName))
			info.FanartImagePath = fanartReal
		} else {
			// ★ 兜底：没有 fanart 用占位图
			info.FanartPath = "/static/nofanart.jpg"
		}
		info.Container = container
		info.FileSize = fileSize
		info.ModTime = modTime

		// ★ 同步维护 dirIndex（与 videoData 在同一临界区内更新）
		dirIndexMu.Lock()
		dirIndex[dir] = append(dirIndex[dir], info)
		dirIndexMu.Unlock()
		dataLock.Unlock()
		return
	}

	// 图片文件：反向关联到同目录的视频
	if isImage {
		isJellyfinPoster := false
		isJellyfinFanart := false
		for _, c := range posterCandidates {
			if strings.EqualFold(name, c) {
				isJellyfinPoster = true
				break
			}
		}
		for _, c := range fanartCandidates {
			if strings.EqualFold(name, c) {
				isJellyfinFanart = true
				break
			}
		}

		// ★ O(1) 查表，不再遍历 videoData
		dirIndexMu.RLock()
		infos := dirIndex[dir]
		dirIndexMu.RUnlock()

		dataLock.Lock()
		for _, info := range infos {
			// ★ 只有「新图体积更大」才覆盖，不再由 Walk 字典序决定结果
			if isJellyfinPoster && biggerImage(info.ImagePath, path) {
				info.PosterPath = fmt.Sprintf("/poster/%s", url.PathEscape(getBaseName(filepath.Base(info.FilePath))))
				info.ImagePath = path
			}
			if isJellyfinFanart && biggerImage(info.FanartImagePath, path) {
				info.FanartPath = fmt.Sprintf("/fanart/%s", url.PathEscape(getBaseName(filepath.Base(info.FilePath))))
				info.FanartImagePath = path
			}
		}
		// 情况2：原名约定 VIDEO_NAME.*，也按体积收敛（保留原 break 语义）
		if !isJellyfinPoster && !isJellyfinFanart {
			videoBase := getBaseName(name)
			for _, info := range infos {
				if getBaseName(filepath.Base(info.FilePath)) == videoBase {
					if biggerImage(info.ImagePath, path) {
						info.PosterPath = fmt.Sprintf("/poster/%s", url.PathEscape(videoBase))
						info.ImagePath = path
					}
					break
				}
			}
		}
		dataLock.Unlock()
		return
	}

	// ★ 所有 .nfo 都不在这里解析：元数据统一由视频分支按
	//   movie.nfo > 番号同名 .nfo 的优先级读取，每部片只 parseNFO 一次。
	//   备份文件（含 num 同名 nfo 在 movie 存在时）保持原样、不读取、不覆盖。
	if isNFO {
		return
	}
}

// 获取基础文件名
func getBaseName(filename string) string {
	// 移除扩展名
	baseName := strings.TrimSuffix(filename, filepath.Ext(filename))
	baseName = strings.TrimSpace(baseName)
	// 移除 pl 后缀
	baseName = rePl.ReplaceAllString(baseName, "")
	// 移除 FHD/HD 后缀
	baseName = reDotHD.ReplaceAllString(baseName, "")
	baseName = reDashHD.ReplaceAllString(baseName, "")
	return strings.TrimSpace(baseName)
	// // 匹配番号格式
	// re := regexp.MustCompile(`(?i)^([a-z]{2,})[-]?(\d+)$`)
	// matches := re.FindStringSubmatch(baseName)
	// if len(matches) != 3 {
	// 	return ""
	// }
	// // 格式化文件名
	// return fmt.Sprintf("%s-%s", strings.ToUpper(matches[1]), matches[2])
}

// 精确匹配演员名：优先结构化 ActorInfos，兜底顿号分隔的 actors 字符串
func videoHasActor(info *VideoInfo, actor string) bool {
	if actor == "" {
		return true
	}
	for _, a := range info.ActorInfos {
		if a.Name == actor {
			return true
		}
	}
	for _, n := range strings.Split(info.Actors, "、") {
		if strings.TrimSpace(n) == actor {
			return true
		}
	}
	return false
}

// 海报命名优先级（从高到低）
var posterCandidates = []string{
	"poster.webp", "poster.jpg", "poster.png",
	"folder.webp", "folder.jpg", "folder.png",
	"cover.webp", "cover.jpg", "cover.png",
	"default.webp", "default.jpg", "default.png",
	"movie.webp", "movie.jpg", "movie.png",
}

// 背景图命名优先级
var fanartCandidates = []string{
	"fanart.webp", "fanart.jpg", "fanart.png",
	"backdrop.webp", "backdrop.jpg", "backdrop.png",
	"background.webp", "background.jpg", "background.png",
	"art.webp", "art.jpg", "art.png",
}

// biggerImage 体积更大者胜：b 不存在/不可读 → 不选；a 为空或已失效 → 直接选 b。
// ★ 严格 > 不 >=：体积相同保留先到的那张，重启不漂移。
// 注意「大文件 ≠ 高画质」：这是零依赖的可解释代理，不是分辨率判断。
func biggerImage(a, b string) bool {
	sb, err := os.Stat(b)
	if err != nil {
		return false
	}
	if a == "" {
		return true
	}
	sa, err := os.Stat(a)
	if err != nil {
		return true
	}
	return sb.Size() > sa.Size()
}

// 在目录中按体积挑最大的图片（Jellyfin 命名 + 原名约定回退）
// ★ 不再「命中即 break」：无论 filepath.Walk 把视频排在图片前还是后，
//
//	这里都会全目录扫一遍候选，保证初值就是最优解。
func findImagesInDir(dir, baseName string) (posterPath, fanartPath string) {
	// 1. Jellyfin 风格命名：所有候选中取体积最大者
	for _, name := range posterCandidates {
		p := filepath.Join(dir, name)
		if biggerImage(posterPath, p) {
			posterPath = p
		}
	}
	for _, name := range fanartCandidates {
		p := filepath.Join(dir, name)
		if biggerImage(fanartPath, p) {
			fanartPath = p
		}
	}

	// 2. 回退：原名约定 VIDEO_NAME.*，同样按体积挑（补上 .jpeg，与 imageExtensions 对齐）
	if posterPath == "" {
		for _, e := range []string{".jpg", ".jpeg", ".png", ".webp"} {
			p := filepath.Join(dir, baseName+e)
			if biggerImage(posterPath, p) {
				posterPath = p
			}
		}
	}

	return posterPath, fanartPath
}

// API 处理函数
func handleAPI(w http.ResponseWriter, r *http.Request) {
	t0 := time.Now()
	defer func() {
		if d := time.Since(t0); d > 50*time.Millisecond {
			qv := r.URL.Query()
			warnf("[api/videos] q=%q letter=%q page=%q 慢请求 %v",
				qv.Get("q"), qv.Get("letter"), qv.Get("page"), d)
		}
	}()
	query := strings.ToLower(r.URL.Query().Get("q"))
	letter := strings.ToLower(r.URL.Query().Get("letter"))
	actor := r.URL.Query().Get("actor")
	// 读取排序参数，默认 "time"（最近更新）
	sortBy := r.URL.Query().Get("sort")
	if sortBy == "" {
		sortBy = "time"
	}
	// 解析分页参数，默认第1页、每页100条
	page, err := strconv.Atoi(r.URL.Query().Get("page"))
	if err != nil || page < 1 {
		page = 1
	}
	perPage, err := strconv.Atoi(r.URL.Query().Get("per_page"))
	if err != nil || perPage <= 0 {
		perPage = appConfig.API.DefaultPerPage
	}
	maxPerPage := appConfig.API.MaxPerPage
	if perPage > maxPerPage {
		perPage = maxPerPage
	}
	// 1. 过滤：遍历启动期预排好的全量快照（已按当前 sortBy 排好序），
	//    命中顺序即最终顺序，无需再 sort.Slice；也不再读 videoData / 持 dataLock。
	sortedSnapshotsMu.RLock()
	snapshot := sortedByTime
	if sortBy == "name" {
		snapshot = sortedByName
	}
	sortedSnapshotsMu.RUnlock()

	all := make([]*VideoInfo, 0, len(snapshot))
	for _, info := range snapshot {
		if info.VideoPath == "" || info.PosterPath == "" { // 防御：快照构建时已过滤
			continue
		}
		// 关键词搜索（模糊匹配标题）
		matchQuery := query == "" || strings.Contains(info.TitleLower, query)
		// 字母筛选：读启动期预计算的 LetterGroup，与三个总览页 data-letter 同一口径
		matchLetter := true
		if letter != "" {
			g := info.LetterGroup
			if letter == "0-9" { // 旧 URL / 书签兼容：映射到数字档
				matchLetter = g == "0"
			} else {
				matchLetter = g == strings.ToUpper(letter)
			}
		}
		if matchQuery && matchLetter && videoHasActor(info, actor) {
			all = append(all, info)
		}
	}

	// 3. 分页
	total := len(all)
	start := (page - 1) * perPage
	if start < 0 || start > total {
		start = total
	}
	end := start + perPage
	if end > total {
		end = total
	}
	pageItems := all[start:end]

	// 4. 只拷贝当前页
	videos := make([]VideoInfo, len(pageItems))
	for i, p := range pageItems {
		videos[i] = *p
	}

	// 5. 批量填充 play_count（1 次 DB 查询）
	if len(videos) > 0 {
		placeholders := make([]string, len(videos))
		args := make([]interface{}, len(videos))
		for i, v := range videos {
			placeholders[i] = "?"
			args[i] = v.BaseName
		}

		dbQuery := "SELECT video_basename, play_count" +
			" FROM play_stats" +
			" WHERE video_basename IN (" + strings.Join(placeholders, ",") + ")"

		rows, err := db.Query(dbQuery, args...)
		if err != nil {
			errorf("查询 play_stats 失败: %v", err)
		} else {
			countMap := make(map[string]int, len(videos))
			for rows.Next() {
				var bn string
				var cnt int
				if rows.Scan(&bn, &cnt) == nil {
					countMap[bn] = cnt
				}
			}
			if err := rows.Err(); err != nil { // ★ 新增：检查遍历错误
				errorf("遍历 play_stats 失败: %v", err)
			}
			_ = rows.Close()
			for i := range videos {
				if cnt, ok := countMap[videos[i].BaseName]; ok {
					videos[i].PlayCount = cnt
				}
			}
		}
	}

	// 6. 返回带 total/page 的结构，方便前端算页数
	w.Header().Set("Content-Type", "application/json")
	if err := json.NewEncoder(w).Encode(map[string]interface{}{
		"total":    total,
		"page":     page,
		"per_page": perPage,
		"sort":     sortBy,
		"letter":   letter,
		"videos":   videos,
	}); err != nil {
		errorf("JSON 编码失败: %v", err)
		http.Error(w, "内部错误", http.StatusInternalServerError)
	}
}

// 播放计数接口
func handlePlayCount(w http.ResponseWriter, r *http.Request) {
	rest := strings.TrimPrefix(r.URL.Path, "/api/play/")
	rest = strings.Trim(rest, "/")
	decoded, err := url.PathUnescape(rest)
	if err != nil || decoded == "" {
		http.Error(w, "bad request", http.StatusBadRequest)
		return
	}
	incrementPlayCount(decoded, clientIP(r))
	w.WriteHeader(http.StatusNoContent)
}

// 包装 http.ResponseWriter，用来捕获状态码
type statusRecorder struct {
	http.ResponseWriter
	status int
}

func (r *statusRecorder) WriteHeader(code int) {
	r.status = code
	r.ResponseWriter.WriteHeader(code)
}

// 请求日志中间件
func logRequest(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		rec := &statusRecorder{w, 200} // 默认 200
		next(rec, r)
		// 只有状态码 >= 400 才打日志
		if rec.status >= 400 {
			warnf("%s %s -> %d (%s)", r.Method, r.RequestURI, rec.status, time.Since(start))
		}
	}
}

// 视频文件处理函数
func handleVideo(w http.ResponseWriter, r *http.Request) {
	urlBase := strings.TrimPrefix(r.URL.Path, "/video/")
	decoded, err := url.PathUnescape(urlBase)
	if err != nil {
		http.NotFound(w, r)
		return
	}

	vbnLock.RLock()
	target := videoByBaseName[decoded]
	vbnLock.RUnlock()

	if target == nil || target.FilePath == "" {
		http.NotFound(w, r)
		return
	}
	http.ServeFile(w, r, target.FilePath)
}

// 海报图片处理函数
func handlePoster(w http.ResponseWriter, r *http.Request) {
	urlBase := strings.TrimPrefix(r.URL.Path, "/poster/")
	decoded, err := url.PathUnescape(urlBase)
	if err != nil {
		http.NotFound(w, r)
		return
	}
	vbnLock.RLock()
	target := videoByBaseName[decoded]
	vbnLock.RUnlock()

	if target == nil || target.ImagePath == "" {
		http.NotFound(w, r)
		return
	}
	http.ServeFile(w, r, target.ImagePath)
}

// 剧照处理函数
func handleFanart(w http.ResponseWriter, r *http.Request) {
	urlBase := strings.TrimPrefix(r.URL.Path, "/fanart/")
	decoded, err := url.PathUnescape(urlBase)
	if err != nil {
		http.NotFound(w, r)
		return
	}

	vbnLock.RLock()
	target := videoByBaseName[decoded]
	vbnLock.RUnlock()

	if target == nil || target.FanartImagePath == "" {
		http.NotFound(w, r)
		return
	}
	// 渲染详情页模板，把视频信息传给前端
	http.ServeFile(w, r, target.FanartImagePath)
}

// URL 形式：/extrafanart/{baseName}/{index}，例如 /extrafanart/ABC-123/0.jpg
func handleExtrafanart(w http.ResponseWriter, r *http.Request) {
	// 去掉前缀 "/extrafanart/"，得到 "baseName/index"
	rest := strings.TrimPrefix(r.URL.Path, "/extrafanart/")
	rest = strings.Trim(rest, "/")
	parts := strings.SplitN(rest, "/", 2)
	if len(parts) != 2 {
		http.NotFound(w, r)
		return
	}
	baseName, idx := parts[0], parts[1]

	decoded, err := url.PathUnescape(baseName)
	if err != nil || decoded == "" {
		http.NotFound(w, r)
		return
	}
	vbnLock.RLock()
	target := videoByBaseName[decoded]
	vbnLock.RUnlock()

	if target == nil {
		http.NotFound(w, r)
		return
	}

	// idx 是序号字符串（如 "0"、"1"），转成下标
	var index int
	if _, err := fmt.Sscanf(idx, "%d", &index); err != nil || index < 0 || index >= len(target.ExtrafanartPaths) {
		http.NotFound(w, r)
		return
	}

	http.ServeFile(w, r, target.ExtrafanartPaths[index])
}

// URL 形式：/extra/{baseName}/{index}，例如 /extra/T38-068/0
func handleExtra(w http.ResponseWriter, r *http.Request) {
	rest := strings.Trim(strings.TrimPrefix(r.URL.Path, "/extra/"), "/")
	parts := strings.SplitN(rest, "/", 2)
	if len(parts) != 2 {
		http.NotFound(w, r)
		return
	}
	decoded, err := url.PathUnescape(parts[0])
	if err != nil || decoded == "" {
		http.NotFound(w, r)
		return
	}
	i, err := strconv.Atoi(parts[1])
	if err != nil || i < 0 {
		http.NotFound(w, r)
		return
	}
	vbnLock.RLock()
	target := videoByBaseName[decoded]
	vbnLock.RUnlock()
	if target == nil || i >= len(target.Extras) {
		http.NotFound(w, r)
		return
	}
	http.ServeFile(w, r, target.Extras[i].Path) // 原生支持 Range，可拖进度
}

// 演员头像处理函数
// URL 形式：/actor-thumb/{baseName}/{actorName}
func handleActorThumb(w http.ResponseWriter, r *http.Request) {
	rest := strings.TrimPrefix(r.URL.Path, "/actor-thumb/")
	rest = strings.Trim(rest, "/")
	parts := strings.SplitN(rest, "/", 2)
	if len(parts) != 2 {
		http.NotFound(w, r)
		return
	}
	baseName, actorName := parts[0], parts[1]

	decoded, err := url.PathUnescape(baseName)
	if err != nil || decoded == "" {
		http.NotFound(w, r)
		return
	}
	actorDecoded, err := url.PathUnescape(actorName)
	if err != nil {
		http.NotFound(w, r)
		return
	}

	vbnLock.RLock()
	target := videoByBaseName[decoded]
	vbnLock.RUnlock()

	if target == nil {
		http.NotFound(w, r)
		return
	}

	// 在结构化演员信息里找对应头像路径
	for _, a := range target.ActorInfos {
		if a.Name == actorDecoded && a.ThumbPath != "" {
			http.ServeFile(w, r, a.ThumbPath)
			return
		}
	}
	http.NotFound(w, r)
}

// /genres/ → 类别总览（genres.html）
func handleGenresList(w http.ResponseWriter, r *http.Request) {
	genres := queryAllGenres()
	data := struct {
		Genres []GenreCardInfo
	}{
		Genres: genres,
	}
	if err := tmpl.ExecuteTemplate(w, "genres.html", data); err != nil {
		errorf("渲染 genres.html 失败: %v", err)
		http.Error(w, "服务器错误", 500)
	}
}

// /genre/{name} → 单个类别的视频列表（genre.html）
func handleGenrePage(w http.ResponseWriter, r *http.Request) {
	// 去掉前缀 "/genre/" 得到类别名
	rest := strings.Trim(strings.TrimPrefix(r.URL.Path, "/genre/"), "/")
	genreName, err := url.PathUnescape(rest)
	if err != nil || genreName == "" {
		http.NotFound(w, r)
		return
	}

	videos := queryVideosByGenre(genreName) // 全量；分页在 handler 里切片

	total := len(videos)
	perPage := 50
	page, _ := strconv.Atoi(r.URL.Query().Get("page"))
	if page < 1 {
		page = 1
	}
	totalPages := (total + perPage - 1) / perPage
	if totalPages < 1 {
		totalPages = 1
	}
	if page > totalPages {
		page = totalPages // ★ 越界页夹回末页，避免 ?page=999 显示空列表
	}
	start := (page - 1) * perPage
	end := start + perPage
	if end > total {
		end = total
	}
	paged := videos[start:end]

	// 中文类别名用 PathEscape，与 queryAllGenres 生成 Link 的口径一致
	base := "/genre/" + url.PathEscape(genreName)
	pageURL := func(p int) string {
		if p < 1 {
			p = 1
		}
		if p > totalPages {
			p = totalPages
		}
		return base + "?page=" + strconv.Itoa(p)
	}

	type pageLink struct {
		Num     int
		URL     string
		Current bool
	}
	// ★ 页码窗口恒为 min(5, totalPages)：靠首页/末页时补齐，不再只剩 3 个按钮
	window := 5
	from, to := page-window/2, page+window/2
	if from < 1 {
		from = 1
	}
	if to > totalPages {
		to = totalPages
	}
	if from == 1 {
		to = from + window - 1
		if to > totalPages {
			to = totalPages
		}
	}
	if to == totalPages {
		from = to - window + 1
		if from < 1 {
			from = 1
		}
	}
	links := make([]pageLink, 0, to-from+1)
	for p := from; p <= to; p++ {
		links = append(links, pageLink{Num: p, URL: pageURL(p), Current: p == page})
	}

	data := struct {
		GenreName  string
		Videos     []GenrePageItem
		Total      int
		Page       int
		PerPage    int
		TotalPages int
		HasPrev    bool
		HasNext    bool
		PrevURL    string
		NextURL    string
		FirstURL   string
		LastURL    string
		PageLinks  []pageLink
	}{
		GenreName:  genreName,
		Videos:     paged,
		Total:      total,
		Page:       page,
		PerPage:    perPage,
		TotalPages: totalPages,
		HasPrev:    page > 1,
		HasNext:    page < totalPages,
		PrevURL:    pageURL(page - 1),
		NextURL:    pageURL(page + 1),
		FirstURL:   pageURL(1),
		LastURL:    pageURL(totalPages),
		PageLinks:  links,
	}
	if err := tmpl.ExecuteTemplate(w, "genre.html", data); err != nil {
		errorf("渲染 genre.html 失败: %v", err)
		http.Error(w, "服务器错误", 500)
	}
}

// 解析Jellyfin格式的nfo文件
func parseNFO(nfoPath string) (
	title, plot, runtime, mpaa, year, premiered, country, tags, genres, num, actors, seriesHint string,
	actorInfos []ActorInfo, director string, parseErr error) {
	data, err := os.ReadFile(nfoPath)
	if err != nil {
		return "", "", "", "", "", "", "", "", "", "", "", "", nil, "", err // ← 显式返回 err
	}
	// 定义nfo的XML结构
	var nfo struct {
		Title     string   `xml:"title"`
		Plot      string   `xml:"plot"`
		Runtime   string   `xml:"runtime"` // 时长（Jellyfin默认单位：分钟）
		Mpaa      string   `xml:"mpaa"`    // 分级
		Year      string   `xml:"year"`
		Premiered string   `xml:"premiered"` // 上映日期（格式：YYYY-MM-DD）
		Country   string   `xml:"country"`   // 国家/地区
		Tags      []string `xml:"tag"`       // 标签（多值）
		Genres    []string `xml:"genre"`     // 类型（多值）
		Num       string   `xml:"num"`       // 编号
		Label     string   `xml:"label"`
		Publisher string   `xml:"publisher"`
		Studio    string   `xml:"studio"`
		Maker     string   `xml:"maker"`
		Director  string   `xml:"director"` // 导演
		Actors    []struct {
			Name      string `xml:"name"`
			Role      string `xml:"role"`
			Thumb     string `xml:"thumb"`
			ThumbPath string `xml:"thumbpath"`
		} `xml:"actor"`
	}
	if err := xml.Unmarshal(data, &nfo); err != nil {
		return "", "", "", "", "", "", "", "", "", "", "", "", nil, "", err
	}
	// 拼接多值字段（和演员的处理逻辑一致，用顿号分隔）
	tagList := make([]string, 0, len(nfo.Tags))
	for _, t := range nfo.Tags {
		if t != "" {
			tagList = append(tagList, t)
		}
	}
	genreList := make([]string, 0, len(nfo.Genres))
	for _, g := range nfo.Genres {
		if g != "" {
			genreList = append(genreList, g)
		}
	}
	actorList := make([]string, 0, len(nfo.Actors))
	for _, a := range nfo.Actors {
		if a.Name != "" {
			actorList = append(actorList, a.Name)
		}
	}

	// 构建结构化演员信息
	actorRoot := strings.TrimSpace(appConfig.Paths.ActorRoot) // 空 = 未配置，绝对/统一目录分支跳过
	nfoDir := filepath.Dir(nfoPath)

	for _, a := range nfo.Actors {
		if a.Name == "" {
			continue
		}
		info := ActorInfo{Name: a.Name, Role: a.Role, ThumbHint: a.Thumb}

		// 优先级1：本地 thumbpath（/actors/xxx/folder.jpg → /srv/video_library_go/actors/xxx/folder.jpg）
		if a.ThumbPath != "" && actorRoot != "" {
			rel := strings.TrimPrefix(a.ThumbPath, "/")
			abs := filepath.Join(actorRoot, rel)
			if _, err := os.Stat(abs); err == nil {
				info.ThumbPath = abs
				debugf("actor thumb [thumbpath]: name=%s hit=%s", a.Name, abs)
			}
		}

		// 优先级 2：<thumb> 按形态分三种
		if info.ThumbPath == "" && a.Thumb != "" {
			switch {
			case strings.HasPrefix(a.Thumb, "http://"),
				strings.HasPrefix(a.Thumb, "https://"):
				info.ThumbPath = a.Thumb // 2a 远程图，直出
				debugf("actor thumb [remote]: name=%s hit=%s", a.Name, a.Thumb)

			case filepath.IsAbs(a.Thumb):
				// 2b Jellyfin 绝对路径（需配置 actor_root）
				if actorRoot != "" {
					abs := filepath.Join(actorRoot, strings.TrimPrefix(a.Thumb, "/"))
					if _, err := os.Stat(abs); err == nil {
						info.ThumbPath = abs
						debugf("actor thumb [abs]: name=%s hit=%s", a.Name, abs)
					}
				}

			default:
				// 2c 相对 NFO 所在目录的文件名
				if !strings.Contains(a.Thumb, "..") {
					abs := filepath.Join(nfoDir, a.Thumb)
					if _, err := os.Stat(abs); err == nil {
						info.ThumbPath = abs
						debugf("actor thumb [nfo-relative]: name=%s hit=%s", a.Name, abs) // ← 只能在 err==nil 内
					}
				}
			}
		}

		// 优先级 3：统一演员目录兜底，保持不动
		if info.ThumbPath == "" && actorRoot != "" {
			actorDir := filepath.Join(actorRoot, "actors", a.Name)
			for _, candidate := range []string{"folder.jpg", "folder.png"} {
				p := filepath.Join(actorDir, candidate)
				if _, err := os.Stat(p); err == nil {
					info.ThumbPath = p
					debugf("actor thumb [actor-root]: name=%s hit=%s", a.Name, p)
					break
				}
			}
		}
		actorInfos = append(actorInfos, info)
	}

	return nfo.Title, nfo.Plot, nfo.Runtime, nfo.Mpaa, nfo.Year, nfo.Premiered,
		nfo.Country, strings.Join(tagList, "、"), strings.Join(genreList, "、"), nfo.Num,
		strings.Join(actorList, "、"),
		pickSeriesHint(nfo.Label, nfo.Publisher, nfo.Studio, nfo.Maker),
		actorInfos, nfo.Director, nil

}

// 电影详情页处理器
func handleDetail(w http.ResponseWriter, r *http.Request) {
	urlBase := strings.TrimPrefix(r.URL.Path, "/detail/")
	decoded, err := url.PathUnescape(urlBase)
	if err != nil || decoded == "" {
		http.NotFound(w, r)
		return
	}
	vbnLock.RLock()
	target := videoByBaseName[decoded]
	vbnLock.RUnlock()

	if target == nil {
		http.NotFound(w, r)
		return
	}

	// 相似视频用局部变量，不写全局对象
	similarVideos := querySimilarVideos(decoded, 24)

	// 用匿名结构体包裹，模板字段名不变，不需要改前端
	// ★ ★ ★ 注意：外层 SimilarVideos 会遮蔽 VideoInfo.SimilarVideos（浅字段优先），
	// ★ ★ ★ VideoInfo 里的 SimilarVideos 不会被模板读到，这是预期行为，勿删该字段结构。
	data := struct {
		*VideoInfo
		SimilarVideos []SimilarVideo
	}{
		VideoInfo:     target,
		SimilarVideos: similarVideos,
	}

	if err := tmpl.ExecuteTemplate(w, "detail.html", data); err != nil {
		errorf("渲染详情页失败: %v", err)
		http.Error(w, "页面错误", 500)
	}
}

//go:embed templates/*.html
var templateFS embed.FS

func main() {
	// 命令行参数（可选指定配置文件路径）
	configPath := flag.String("config", "config.yaml", "配置文件路径")
	flag.Parse()

	// 加载配置
	var err error
	appConfig, err = LoadConfig(*configPath)
	if err != nil {
		log.Fatalf("加载配置失败: %v", err)
	}

	// 设置日志级别
	SetLogLevel(appConfig.Log.Level)

	// ★ 放在 SetLogLevel 之后，保证这行一定按配置级别打出来
	if len(appConfig.Server.TrustedProxies) == 0 {
		infof("未配置可信反代 (server.trusted_proxies)，IP 冷却直接使用 RemoteAddr")
	} else {
		infof("可信反代: %v", appConfig.Server.TrustedProxies)
	}

	stage := func(name string, since time.Time) {
		infof("[启动] %-14s 耗时 %v", name, time.Since(since))
	}
	tScan := time.Now()

	dirs := appConfig.Directories
	if len(dirs) == 0 {
		log.Fatal("No directories configured in config.yaml")
	}

	dirIndex = make(map[string][]*VideoInfo)
	// 并行扫描所有目录
	var wg sync.WaitGroup
	for _, dir := range dirs {
		wg.Add(1)
		go scanDirectory(dir, &wg)
	}
	wg.Wait()
	stage("扫描目录", tScan)

	t := time.Now()
	// 扫描结束后一次性建目录索引（O(n)）
	buildDirIndex()
	linkExtrafanart()
	linkExtras()
	linkSubtitles() // ★ 新增：字幕关联（第 1 步）
	stage("关联/索引", t)

	t = time.Now()
	// 初始化数据库 + 建立演员索引
	fillActorThumbsFromDisk()
	initDB()
	buildActorIndex()
	buildBaseNameIndex()
	// 统一排序所有剧照（只排一次）
	sortAllExtrafanart()
	buildDerivedFields()
	// 建立系列前缀索引
	buildSeriesIndex()
	stage("DB+派生字段", t)
	t = time.Now()
	buildSortedSnapshots() // 必须在所有会写 VideoInfo 的启动步骤之后
	stage("预排序快照", t)
	// 统计视频数量
	var totalVideos int
	dataLock.RLock()
	for _, info := range videoData {
		if info.VideoPath != "" && info.PosterPath != "" {
			totalVideos++
		}
	}
	dataLock.RUnlock()

	infof("Total videos found: %d", totalVideos)

	// 设置路由（添加日志中间件）
	tmpl, err = template.New("").Funcs(template.FuncMap{
		"split": func(s, sep string) []string {
			if s == "" {
				return []string{}
			}
			return strings.Split(s, sep)
		},
	}).ParseFS(templateFS, "templates/*.html")
	if err != nil {
		log.Fatalf("解析模板失败: %v", err)
	}

	// 平级注册所有路由
	http.Handle("/static/", http.StripPrefix("/static/", http.FileServer(http.Dir(appConfig.Paths.Static))))
	http.HandleFunc("/api/videos", logRequest(handleAPI))
	http.HandleFunc("/video/", logRequest(handleVideo))
	http.HandleFunc("/poster/", logRequest(handlePoster))
	http.HandleFunc("/fanart/", logRequest(handleFanart))
	http.HandleFunc("/extrafanart/", logRequest(handleExtrafanart))
	http.HandleFunc("/extra/", logRequest(handleExtra))
	http.HandleFunc("/detail/", logRequest(handleDetail))
	http.HandleFunc("/actor-thumb/", logRequest(handleActorThumb))
	http.HandleFunc("/actor/", logRequest(handleActorPage))
	http.HandleFunc("/actors/", logRequest(handleActorsList))
	http.HandleFunc("/genres/", logRequest(handleGenresList))
	http.HandleFunc("/genre/", logRequest(handleGenrePage))
	http.HandleFunc("/serieslist", logRequest(handleSeriesList))
	http.HandleFunc("/series/", logRequest(handleSeriesPage))
	http.HandleFunc("/api/videos/", logRequest(handleAPIVideoDetail))
	http.HandleFunc("/api/actors", logRequest(handleAPIActors))
	http.HandleFunc("/api/actors/", logRequest(handleAPIActorDetail))
	http.HandleFunc("/api/genres", logRequest(handleAPIGenres))
	http.HandleFunc("/api/genres/", logRequest(handleAPIGenreDetail))
	http.HandleFunc("/api/series", logRequest(handleAPISeries))
	http.HandleFunc("/api/series/", logRequest(handleAPISeriesDetail))
	http.HandleFunc("/subtitle/", logRequest(handleSubtitle))
	http.HandleFunc("/api/play/", logRequest(handlePlayCount))

	// 根路由（首页）
	http.HandleFunc("/", logRequest(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.NotFound(w, r)
			return
		}

		// 用 ExecuteTemplate 显式指定 index.html
		if err := tmpl.ExecuteTemplate(w, "index.html", map[string]interface{}{
			"total_videos": totalVideos,
		}); err != nil {
			log.Printf("渲染首页失败: %v", err)
			http.Error(w, "服务器错误", 500)
		}
	}))

	// 启动服务器
	addr := appConfig.Addr()
	infof("Starting server on %s", addr)
	if err := http.ListenAndServe(addr, nil); err != nil {
		log.Fatalf("Error starting server: %v", err)
	}
}

func buildDirIndex() {
	dataLock.RLock()
	idx := make(map[string][]*VideoInfo, len(videoData))
	for _, info := range videoData {
		dir := filepath.Dir(info.FilePath)
		idx[dir] = append(idx[dir], info)
	}
	dataLock.RUnlock()

	// 每个目录内的视频列表按 FilePath 排序，保证顺序稳定（infos[0] 确定）
	for _, list := range idx {
		sort.Slice(list, func(i, j int) bool {
			return list[i].FilePath < list[j].FilePath
		})
	}

	dirIndexMu.Lock()
	dirIndex = idx
	dirIndexMu.Unlock()
	infof("目录索引建立完成，共 %d 个目录", len(dirIndex))
}

func sortAllExtrafanart() {
	dataLock.Lock()
	defer dataLock.Unlock()
	for _, info := range videoData {
		if len(info.ExtrafanartPaths) > 1 {
			sort.Strings(info.ExtrafanartPaths)
		}
	}
}

func linkExtrafanart() {
	dataLock.Lock()
	defer dataLock.Unlock()

	dirIndexMu.RLock()
	defer dirIndexMu.RUnlock()

	n := 0
	for videoDir, shots := range pendingFanart {
		infos := dirIndex[videoDir]
		if len(infos) == 0 {
			warnf("%s 下有 %d 张剧照但没找到视频", videoDir, len(shots))
			continue
		}
		infos[0].ExtrafanartPaths = append(infos[0].ExtrafanartPaths, shots...)
		n += len(shots)
	}
	infof("关联剧照 %d 张", n)
	//释放缓存，全部剧照路径字符串可回收
	pendingFanart = nil
}

func linkExtras() {
	dataLock.Lock()
	defer dataLock.Unlock()

	dirIndexMu.RLock()
	defer dirIndexMu.RUnlock()

	n := 0
	for mainDir, paths := range pendingExtras {
		infos := dirIndex[mainDir]
		if len(infos) == 0 {
			warnf("%s 下有附加视频但没找到主片", mainDir)
			continue
		}
		sort.Strings(paths) // 多个扫描根重叠时再兜一次确定序
		host := infos[0]    // buildDirIndex 已按 FilePath 排序，与 linkExtrafanart 同一规则
		for i, p := range paths {
			host.Extras = append(host.Extras, ExtraVideo{
				Title: getBaseName(filepath.Base(p)),
				URL:   fmt.Sprintf("/extra/%s/%d", url.PathEscape(host.BaseName), i),
				Path:  p,
			})
		}
		n += len(paths)
	}
	pendingExtras = nil
	infof("关联附加视频 %d 个", n)
}

// 一次性载入演员名 → ID 映射
func loadActorIDs() map[string]int64 {
	rows, err := db.Query(`SELECT id, name FROM actors`)
	if err != nil {
		errorf("载入演员索引失败: %v", err)
		return nil
	}
	defer rows.Close()
	m := make(map[string]int64, 1024)
	for rows.Next() {
		var id int64
		var name string
		if err := rows.Scan(&id, &name); err != nil {
			continue
		}
		m[name] = id
	}
	infof("载入 %d 个演员 ID", len(m))
	return m
}

// 目录名末尾 [演员A,演员B] → 演员名列表（NFO 没给演员时兜底）
func actorNamesFromDir(dir string) []string {
	base := filepath.Base(dir)
	open := strings.LastIndex(base, "[")
	if open < 0 || !strings.HasSuffix(strings.TrimSpace(base), "]") {
		return nil
	}
	inner := strings.TrimSuffix(strings.TrimSpace(base[open+1:]), "]")
	var out []string
	for _, p := range strings.Split(inner, ",") {
		if nm := strings.TrimSpace(p); nm != "" {
			out = append(out, nm)
		}
	}
	return out
}

var actorPhotoExts = []string{".webp", ".jpg", ".jpeg", ".png"}

// 为每部视频的 ActorInfos 补齐同目录照片，直接写回 videoData。
// 必须在 initDB()/buildActorIndex()/buildDerivedFields() 之前调用
func fillActorThumbsFromDisk() {
	type task struct {
		info  *VideoInfo
		dir   string
		infos []ActorInfo
	}

	// 1) 读锁拷快照
	dataLock.RLock()
	tasks := make([]task, 0, len(videoData))
	for _, info := range videoData {
		if info.FilePath == "" {
			continue
		}
		cp := make([]ActorInfo, len(info.ActorInfos))
		copy(cp, info.ActorInfos)
		tasks = append(tasks, task{
			info:  info,
			dir:   filepath.Dir(info.FilePath),
			infos: cp,
		})
	}
	dataLock.RUnlock()

	// 2) 锁外做文件系统探测
	for i := range tasks {
		t := &tasks[i]

		if len(t.infos) == 0 { // NFO 无演员 → 目录名 [A,B] 兜底
			for _, nm := range actorNamesFromDir(t.dir) {
				t.infos = append(t.infos, ActorInfo{Name: nm})
			}
		}

		for j := range t.infos {
			a := &t.infos[j]
			// parseNFO 已解析出图片路径（<thumb>/<thumbpath>/统一目录），跳过同名探测
			if a.ThumbPath != "" {
				continue
			}
			nm := strings.TrimSpace(a.Name)
			if nm == "" {
				continue
			}

			// ★ 候选顺序：NFO <thumb> 给的文件名（最可信）→ 演员名
			var candidates []string
			if h := strings.TrimSpace(a.ThumbHint); h != "" &&
				!strings.HasPrefix(h, "http://") && !strings.HasPrefix(h, "https://") {
				base := strings.TrimSuffix(filepath.Base(h), filepath.Ext(h))
				if base != "" && base != nm {
					candidates = append(candidates, base)
				}
			}
			candidates = append(candidates, nm)

			for _, c := range candidates {
				found := false
				for _, e := range actorPhotoExts { // .webp → .jpg → .jpeg → .png，顺序确定
					p := filepath.Join(t.dir, c+e)
					if _, err := os.Stat(p); err == nil {
						a.ThumbPath = p
						debugf("actor thumb [disk-fallback]: name=%s hint=%s hit=%s", nm, a.ThumbHint, p)
						found = true
						break
					}
				}
				if found {
					break
				}
			}
		}
	}

	// 3) 写回指针
	dataLock.Lock()
	for _, t := range tasks {
		t.info.ActorInfos = t.infos
	}
	dataLock.Unlock()
	infof("演员同目录照片探测完成，共 %d 部视频", len(tasks))
}

func buildDerivedFields() {
	actorIDs := loadActorIDs() // I/O 放在锁外

	dataLock.Lock() // 写锁，确实在写
	defer dataLock.Unlock()

	for _, info := range videoData {
		if info.Subtitles == nil {
			info.Subtitles = []SubtitleTrack{} // ★ 无字幕输出 [] 而不是 null
		}
		info.Genres = splitGenres(info.Genre)
		// 预计算 TitleLower，handleAPI 里直接用
		info.TitleLower = strings.ToLower(info.Title)
		info.BaseNameLower = strings.ToLower(info.BaseName)
		info.LetterGroup = firstLetterGroup(info.Title) // 入参与改前 handleAPI 一致：原始 Title，不是 TitleLower

		if len(info.ExtrafanartPaths) > 0 {
			urls := make([]string, len(info.ExtrafanartPaths))
			for i := range info.ExtrafanartPaths {
				urls[i] = fmt.Sprintf("/extrafanart/%s/%d",
					url.PathEscape(info.BaseName), i)
			}
			info.Extrafanart = urls
		}

		for j := range info.ActorInfos {
			a := &info.ActorInfos[j]
			if id, ok := actorIDs[a.Name]; ok {
				a.ID = id
			}
			if a.ThumbPath == "" {
				continue
			}
			if strings.HasPrefix(a.ThumbPath, "http://") || strings.HasPrefix(a.ThumbPath, "https://") {
				a.Thumb = a.ThumbPath
			} else {
				a.Thumb = fmt.Sprintf("/actor-thumb/%s/%s",
					url.PathEscape(info.BaseName), url.PathEscape(a.Name))
			}
		}
	}
	infof("派生字段预构建完成")
}
