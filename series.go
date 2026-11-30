package main

import (
	"database/sql"
	"net/http"
	"net/url"
	"sort"
	"strconv"
	"strings"
	"time"
)

// ---------- 系列（编号前缀）数据结构 ----------

type SeriesCardInfo struct {
	Name  string
	Count int
	Thumb string
	Link  string
	Group string // ★ 首字母（0 / A-Z / #），供右侧字母条过滤
}

type SeriesPageItem struct {
	BaseName   string
	Title      string
	PosterPath string
	DetailPath string
	ModTime    time.Time
}

// ---------- DB 操作 ----------

func ensureSeries(name string) int64 {
	name = strings.TrimSpace(name)
	if name == "" {
		return 0
	}

	// RETURNING id（修复 LastInsertId 返回 0 的 bug）
	row := db.QueryRow(`INSERT OR IGNORE INTO series (name) VALUES (?) RETURNING id`, name)
	var id int64
	if err := row.Scan(&id); err == nil && id > 0 {
		return id
	}

	// INSERT OR IGNORE 被忽略（已存在），查询现有 ID
	if err := db.QueryRow(`SELECT id FROM series WHERE name = ?`, name).Scan(&id); err != nil {
		errorf("ensureSeries: 查询失败 name=%s err=%v", name, err)
		return 0
	}
	return id
}

func rebuildSeriesLinks(baseName string, seriesPrefix string) {
	if seriesPrefix == "" {
		return
	}

	sid := ensureSeries(seriesPrefix)
	if sid == 0 {
		warnf("rebuildSeriesLinks: ensureSeries返回0 prefix=%s base=%s", seriesPrefix, baseName)
		return
	}

	_, err := db.Exec(
		`INSERT OR IGNORE INTO video_series (video_basename, series_id) VALUES (?, ?)`,
		baseName, sid)
	if err != nil {
		errorf("rebuildSeriesLinks: INSERT失败 base=%s series=%s err=%v", baseName, seriesPrefix, err)
	}
}

// ---------- 查询函数 ----------

func queryAllSeries() []SeriesCardInfo {
	debugf("queryAllSeries: 开始")

	rows, err := db.Query(`
		SELECT s.name,
		       COUNT(vs.video_basename) AS cnt,
		       (
		           SELECT vs2.video_basename
		           FROM video_series vs2
		           WHERE vs2.series_id = s.id
		           ORDER BY vs2.video_basename
		           LIMIT 1
		       ) AS first_bn
		FROM series s
		LEFT JOIN video_series vs ON s.id = vs.series_id
		GROUP BY s.id, s.name
		HAVING cnt > 0
		ORDER BY s.name
	`)
	if err != nil {
		errorf("queryAllSeries: SQL 失败: %v", err)
		return nil
	}
	if rows != nil {
		defer func() {
			if err := rows.Close(); err != nil {
				warnf("queryAllSeries: rows.Close 失败: %v", err)
			}
		}()
	}

	vbnLock.RLock()
	defer vbnLock.RUnlock()

	var list []SeriesCardInfo
	for rows.Next() {
		var si SeriesCardInfo
		var firstBN sql.NullString
		if err := rows.Scan(&si.Name, &si.Count, &firstBN); err != nil {
			errorf("queryAllSeries: Scan 失败: %v", err)
			continue
		}
		si.Link = "/series/" + url.PathEscape(si.Name)
		si.Group = firstLetterGroup(si.Name)
		if firstBN.Valid {
			if v, ok := videoByBaseName[firstBN.String]; ok {
				if v.FanartImagePath != "" {
					si.Thumb = v.FanartPath
				} else {
					si.Thumb = v.PosterPath
				}
			}
		}
		list = append(list, si)
	}

	// ★ 检查迭代过程中是否有错误
	if err := rows.Err(); err != nil {
		errorf("queryAllSeries: 迭代错误: %v", err)
	}

	debugf("queryAllSeries: 返回 %d 个系列", len(list))
	sort.SliceStable(list, func(i, j int) bool {
		ki, kj := groupOrderKey(list[i].Group), groupOrderKey(list[j].Group)
		if ki != kj {
			return ki < kj
		}
		return list[i].Name < list[j].Name
	})
	return list
}

func queryVideosBySeries(seriesName string) []SeriesPageItem {
	var sid int64
	if err := db.QueryRow(`SELECT id FROM series WHERE name = ?`, seriesName).Scan(&sid); err != nil {
		warnf("queryVideosBySeries: 系列不存在 %q: %v", seriesName, err)
		return nil
	}

	rows, err := db.Query(`
		SELECT vs.video_basename
		FROM video_series vs
		WHERE vs.series_id = ?
		ORDER BY vs.video_basename
	`, sid)
	if err != nil {
		errorf("queryVideosBySeries: 查询失败: %v", err)
		return nil
	}
	if rows != nil {
		defer func() {
			if err := rows.Close(); err != nil {
				warnf("queryVideosBySeries: rows.Close 失败: %v", err)
			}
		}()
	}

	var basenames []string
	for rows.Next() {
		var bn string
		if err := rows.Scan(&bn); err != nil {
			warnf("queryVideosBySeries: Scan baseName 失败: %v", err)
			continue
		}
		basenames = append(basenames, bn)
	}

	if err := rows.Err(); err != nil {
		errorf("queryVideosBySeries: 迭代错误: %v", err)
	}

	vbnLock.RLock()
	defer vbnLock.RUnlock()

	var results []SeriesPageItem
	for _, bn := range basenames {
		v, ok := videoByBaseName[bn]
		if !ok {
			warnf("queryVideosBySeries: videoByBaseName 中找不到 %s", bn)
			continue
		}
		thumb := v.PosterPath
		if v.FanartImagePath != "" {
			thumb = v.FanartPath
		}
		results = append(results, SeriesPageItem{
			BaseName:   v.BaseName,
			Title:      v.Title,
			PosterPath: thumb,
			DetailPath: "/detail/" + url.PathEscape(v.BaseName),
			ModTime:    v.ModTime,
		})
	}
	return results
}

// ---------- 初始化索引构建 ----------

// pickSeriesHint：NFO 四标签按 label > publisher > studio > maker 取第一个有效值，
// 并把「来自哪一级」编码进返回值："1|AB" / "3|xx系列"。
// 级别用于 buildSeriesIndex 桶内归一：label(1) 跨片也压 studio(3)。
// 空串或纯连字符占位（--- / ----）视为「没填」。
func pickSeriesHint(label, publisher, studio, maker string) string {
	for i, s := range []string{label, publisher, studio, maker} {
		s = strings.TrimSpace(s)
		if s == "" || strings.Trim(s, "-") == "" {
			continue
		}
		return strconv.Itoa(i+1) + "|" + s
	}
	return ""
}

// splitSeriesHint：拆出纯名字与级别；落库只用 name，rank 只参与桶内比较。
// rank: 1=label 2=publisher 3=studio 4=maker 0=无标签（编号兜底名）
func splitSeriesHint(h string) (name string, rank int) {
	if i := strings.IndexByte(h, '|'); i > 0 {
		rank, _ = strconv.Atoi(h[:i])
		return h[i+1:], rank
	}
	return h, 0
}

// seriesKeyFromBase：编号兜底键（仅 NFO 四标签都无效时使用）。
// 系列名 = 开头连续同类字符那一段；-/_ 只是让扫描自然停下的「非同类字符」，
// 不参与系列名，带不带分隔符都一样；字母前缀统一大写，数字前缀原样（含前导零）。
// 整串就是前缀（无编号部分）或非 ASCII 开头 → ""，调用方跳过。
func seriesKeyFromBase(s string) string {
	b := strings.TrimSpace(s)
	if b == "" {
		return ""
	}
	isDigit := func(c byte) bool { return c >= '0' && c <= '9' }
	isLetter := func(c byte) bool { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') }

	i := 0
	switch {
	case isDigit(b[0]):
		for i < len(b) && isDigit(b[i]) {
			i++
		}
	case isLetter(b[0]):
		for i < len(b) && isLetter(b[i]) {
			i++
		}
	default:
		return "" // 中文/符号开头
	}
	if i == 0 || i >= len(b) {
		return "" // 整串就是前缀、没有编号部分 → 不归系列
	}
	prefix := b[:i]
	if isDigit(b[0]) {
		return prefix // 082919 / 123456 / 300：纯数字原样
	}
	return strings.ToUpper(prefix) // n/N → N，ab/AB → AB
}

func buildSeriesIndex() {
	infof("开始建立系列索引（NFO label/publisher/studio/maker > 编号规则）...")

	// 全表 DELETE，顺序：先子表后父表，检查错误
	// 全量重建：系列派生自 NFO 四标签 / <num> / 文件名，无独立真源，必须清掉旧关联再重算。
	// createSchema() 已 DROP 重建过，这两句在当前启动流程里是冗余的，保留作幂等防御。
	if _, err := db.Exec("DELETE FROM video_series"); err != nil {
		errorf("buildSeriesIndex: DELETE video_series 失败: %v", err)
		return
	}
	if _, err := db.Exec("DELETE FROM series"); err != nil {
		errorf("buildSeriesIndex: DELETE series 失败: %v", err)
		return
	}

	dataLock.RLock()
	type task struct {
		baseName string
		bucket   string // 编号前缀归并键：永远从编号算，与标签无关
		hint     string // 该片候选名（已拆掉级别编码）
		rank     int    // 0 = 编号兜底名；1..4 = label/publisher/studio/maker
	}
	var tasks []task
	for _, info := range videoData {
		if info.BaseName == "" {
			continue
		}
		// ① 归并键：标签不参与，只认编号（<num> 优先，文件名兜底）
		bucket := seriesKeyFromBase(info.Num)
		if bucket == "" {
			bucket = seriesKeyFromBase(info.BaseName)
		}
		hint, rank := splitSeriesHint(info.SeriesHint)
		hint = strings.TrimSpace(hint)

		if bucket == "" {
			// 无编号前缀：只能用标签自成一组，不参与编号归并
			if hint == "" {
				continue
			}
			tasks = append(tasks, task{
				baseName: info.BaseName,
				bucket:   "self:" + info.BaseName,
				hint:     hint,
				rank:     rank,
			})
			continue
		}
		if hint == "" {
			hint = bucket // rank 保持 0 = 编号兜底名
		}
		tasks = append(tasks, task{
			baseName: info.BaseName,
			bucket:   bucket,
			hint:     hint,
			rank:     rank,
		})
	}
	dataLock.RUnlock()

	// 确定序：桶内「谁先出现」不随 map 遍历漂移，同级平票取 baseName 第一个
	sort.Slice(tasks, func(i, j int) bool { return tasks[i].baseName < tasks[j].baseName })

	// ② 桶内归一：
	//    · 有标签压无标签（rank>0 压 rank=0）
	//    · 标签之间数字小的胜出 → label(1) 跨片也压 studio(3)
	//    · 全桶都是编号兜底名 → 保留编号名
	//    · 同级不同值 → 按已排好的 baseName 取第一个
	type cand struct {
		name string
		rank int
	}
	canonical := make(map[string]cand, len(tasks))
	for _, t := range tasks {
		prev, ok := canonical[t.bucket]
		if !ok || (t.rank > 0 && (prev.rank == 0 || t.rank < prev.rank)) {
			canonical[t.bucket] = cand{name: t.hint, rank: t.rank}
		}
	}
	for b, c := range canonical {
		if c.name != b {
			debugf("series-normalize: bucket=%s -> name=%s rank=%d", b, c.name, c.rank)
		}
	}

	debugf("buildSeriesIndex: 共 %d 个视频需要建索引，%d 个归并桶", len(tasks), len(canonical))

	for _, t := range tasks {
		rebuildSeriesLinks(t.baseName, canonical[t.bucket].name)
	}

	// 统计 DB 实际落库数量（调试用，debug 级别）
	rows, err := db.Query(`
		SELECT s.name, COUNT(*)
		FROM series s
		JOIN video_series v ON v.series_id = s.id
		GROUP BY s.name ORDER BY s.name`)
	if err != nil {
		errorf("buildSeriesIndex: 统计查询失败: %v", err)
	} else {
		for rows.Next() {
			var n string
			var c int
			if err := rows.Scan(&n, &c); err != nil {
				warnf("buildSeriesIndex: 统计 Scan 失败: %v", err)
				continue
			}
			debugf("series-db: name=%s count=%d", n, c)
		}
		if err := rows.Err(); err != nil {
			errorf("buildSeriesIndex: 统计迭代错误: %v", err)
		}
		// ★ 立刻归还连接，不靠函数返回时的 defer
		if err := rows.Close(); err != nil {
			warnf("buildSeriesIndex: 统计 rows.Close 失败: %v", err)
		}
	}

	infof("系列前缀索引建立完成")
}

// ---------- Handler 函数 ----------

func handleSeriesList(w http.ResponseWriter, r *http.Request) {
	series := queryAllSeries()
	data := struct {
		Series []SeriesCardInfo
	}{
		Series: series,
	}
	if err := tmpl.ExecuteTemplate(w, "serieslist.html", data); err != nil {
		errorf("渲染 serieslist.html 失败: %v", err)
		http.Error(w, "服务器错误", 500)
	}
}

func handleSeriesPage(w http.ResponseWriter, r *http.Request) {
	// ★ 直接 unescape，不需要先 escape
	rest := strings.Trim(strings.TrimPrefix(r.URL.Path, "/series/"), "/")
	seriesName, err := url.PathUnescape(rest)
	if err != nil || seriesName == "" {
		http.Error(w, "无效系列名", 400)
		return
	}

	videos := queryVideosBySeries(seriesName)

	sortBy := r.URL.Query().Get("sort")
	if sortBy == "" {
		sortBy = "name"
	}
	switch sortBy {
	case "time":
		sort.Slice(videos, func(i, j int) bool {
			if !videos[i].ModTime.Equal(videos[j].ModTime) {
				return videos[i].ModTime.After(videos[j].ModTime)
			}
			return videos[i].BaseName < videos[j].BaseName // tiebreaker
		})
	default:
		sort.Slice(videos, func(i, j int) bool {
			return strings.ToLower(videos[i].Title) < strings.ToLower(videos[j].Title)
		})
	}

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
		page = totalPages // ?page=999 会显示空列表
	}
	start := (page - 1) * perPage
	end := start + perPage
	if end > total {
		end = total
	}
	paged := videos[start:end]

	// ★ 分页 URL 全在后端算好：中文系列名用 PathEscape（与 queryAllSeries 的 Link 同口径），
	//   翻页保留 sort，模板只做 if/range，不需要算术或 urlencode 函数。
	base := "/series/" + url.PathEscape(seriesName)
	sortQS := ""
	if sortBy != "" && sortBy != "name" {
		sortQS = "&sort=" + url.QueryEscape(sortBy)
	}
	pageURL := func(p int) string {
		if p < 1 {
			p = 1
		}
		if p > totalPages {
			p = totalPages
		}
		return base + "?page=" + strconv.Itoa(p) + sortQS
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
		SeriesName string
		Videos     []SeriesPageItem
		Total      int
		Page       int
		PerPage    int
		TotalPages int
		Sort       string
		HasPrev    bool
		HasNext    bool
		PrevURL    string
		NextURL    string
		FirstURL   string
		LastURL    string
		PageLinks  []pageLink
	}{
		SeriesName: seriesName,
		Videos:     paged,
		Total:      total,
		Page:       page,
		PerPage:    perPage,
		TotalPages: totalPages,
		Sort:       sortBy,
		HasPrev:    page > 1,
		HasNext:    page < totalPages,
		PrevURL:    pageURL(page - 1),
		NextURL:    pageURL(page + 1),
		FirstURL:   pageURL(1),
		LastURL:    pageURL(totalPages),
		PageLinks:  links,
	}
	if err := tmpl.ExecuteTemplate(w, "series.html", data); err != nil {
		errorf("渲染 series.html 失败: %v", err)
		http.Error(w, "服务器错误", 500)
	}
}
