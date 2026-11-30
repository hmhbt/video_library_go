package main

import (
	"database/sql"
	"net/http"
	"net/url"
	"sort"
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/mozillazg/go-pinyin"
)

// buildActorIndex 扫描完成后调用：建立演员索引
func buildActorIndex() {
	infof("开始建立演员索引...")

	// 1. 先持有读锁，把需要的数据快照到局部变量
	dataLock.RLock()
	type task struct {
		baseName   string
		actorInfos []ActorInfo // 演员信息表
		genres     []string    // 类型列表
	}
	var tasks []task
	for _, info := range videoData {
		var infos []ActorInfo
		if len(info.ActorInfos) > 0 {
			infos = make([]ActorInfo, len(info.ActorInfos))
			copy(infos, info.ActorInfos)
		}
		tasks = append(tasks, task{
			baseName:   info.BaseName,
			actorInfos: infos,
			genres:     splitGenres(info.Genre), // 拆 genre
		})
	}
	dataLock.RUnlock()
	// 读锁在这里就释放了

	// 2. 在锁外写数据库，避免死锁
	for _, t := range tasks {
		if len(t.actorInfos) > 0 {
			rebuildActorLinks(t.baseName, t.actorInfos)
		}
		// ★ 新增：写 genre 关联
		if len(t.genres) > 0 {
			rebuildGenreLinks(t.baseName, t.genres)
		}
	}
	infof("演员索引建立完成，涉及 %d 个视频", len(tasks))
}

func buildBaseNameIndex() {
	vbnLock.Lock()
	defer vbnLock.Unlock()

	videoByBaseName = make(map[string]*VideoInfo, len(videoData))

	dataLock.RLock()
	for _, v := range videoData {
		if v.BaseName != "" {
			videoByBaseName[v.BaseName] = v
		}
	}
	dataLock.RUnlock()

	infof("BaseName 反向索引建立完成，共 %d 条", len(videoByBaseName))
}

// ---------- 单个演员作品墙 ----------
func handleActorPage(w http.ResponseWriter, r *http.Request) {
	idStr := strings.TrimPrefix(r.URL.Path, "/actor/")
	id, err := strconv.Atoi(idStr)
	if err != nil || id <= 0 {
		http.Error(w, "无效ID", 400)
		return
	}

	// 存在性校验 + 取名字（404 逻辑）
	var name sql.NullString
	if err := db.QueryRow("SELECT name FROM actors WHERE id = ?", id).Scan(&name); err != nil {
		if err == sql.ErrNoRows {
			http.Error(w, "演员不存在", 404)
			return
		}
		http.Error(w, "数据库错误", 500)
		return
	}

	//  ① 顶部封面：改从 video_actors 取最新一部片的该演员照片
	//  actors.thumb 已不再写入，查不到时 cover 为空串，模板自然不显示
	var cover sql.NullString
	_ = db.QueryRow(
		`SELECT thumb FROM video_actors
		  WHERE actor_id = ? AND thumb <> ''
		  ORDER BY video_basename DESC LIMIT 1`, id).Scan(&cover)

	// ② 影片列表：多取一列 thumb
	rows, err := db.Query(
		`SELECT video_basename, COALESCE(thumb, '')
		   FROM video_actors WHERE actor_id = ? ORDER BY video_basename`, id)
	if err != nil {
		http.Error(w, "数据库查询失败", 500)
		return
	}
	defer rows.Close()

	type MovieItem struct {
		BaseName   string
		Title      string
		PosterPath string
		DetailPath string
		ActorThumb string
	}
	var movies []MovieItem
	for rows.Next() {
		var bn, actorThumb string // 多接一个
		if err := rows.Scan(&bn, &actorThumb); err != nil {
			continue
		}
		vbnLock.RLock()
		v := videoByBaseName[bn]
		vbnLock.RUnlock()
		if v == nil {
			continue
		}
		movies = append(movies, MovieItem{
			BaseName:   v.BaseName,
			Title:      v.Title,
			PosterPath: v.PosterPath,
			DetailPath: "/detail/" + url.PathEscape(v.BaseName),
			ActorThumb: actorThumb, // 该片对应的头像，模板想用就用
		})
	}

	total := len(movies)
	sortBy := r.URL.Query().Get("sort")
	if sortBy == "" {
		sortBy = "time"
	}
	switch sortBy {
	case "name":
		sort.Slice(movies, func(i, j int) bool {
			return strings.ToLower(movies[i].Title) < strings.ToLower(movies[j].Title)
		})
	default:
		// 保持 DB 的 ORDER BY video_basename 顺序
	}

	perPage := 30
	page, err := strconv.Atoi(r.URL.Query().Get("page"))
	if err != nil || page < 1 {
		page = 1
	}
	start := (page - 1) * perPage
	if start < 0 || start > total {
		start = total
	}
	end := start + perPage
	if end > total {
		end = total
	}
	movies = movies[start:end]

	tmpl.ExecuteTemplate(w, "actor.html", map[string]interface{}{
		"ActorID":   id,
		"ActorName": nullStr(name),
		"Thumb":     nullStr(cover), // 由 thumb 改成 cover
		"Movies":    movies,
		"Total":     total,
		"Page":      page,
		"PerPage":   perPage,
	})
}

// ---------- 演员总览（按首字母分组） ----------

func handleActorsList(w http.ResponseWriter, r *http.Request) {
	rows, err := db.Query(`
    SELECT a.id, a.name,
           COALESCE(
               (SELECT va.thumb FROM video_actors va
                 WHERE va.actor_id = a.id AND va.thumb <> ''
                 ORDER BY va.video_basename DESC LIMIT 1),
               ''
           ) AS image_url,
           (SELECT COUNT(*) FROM video_actors vc WHERE vc.actor_id = a.id) AS video_count
    FROM actors a
    WHERE EXISTS (SELECT 1 FROM video_actors v WHERE v.actor_id = a.id)
    ORDER BY a.name
`)
	if err != nil {
		http.Error(w, "数据库查询失败", 500)
		return
	}
	defer rows.Close()

	type ActorItem struct {
		ID         int    `json:"id"`
		Name       string `json:"name"`
		Thumb      string `json:"thumb"`
		MovieCount int    `json:"movie_count"`
		Group      string `json:"group"`
	}

	groups := make(map[string][]ActorItem)
	var order []string
	for rows.Next() {
		var a ActorItem
		if err := rows.Scan(&a.ID, &a.Name, &a.Thumb, &a.MovieCount); err != nil {
			continue
		}
		a.Group = firstLetterGroup(a.Name)
		if _, ok := groups[a.Group]; !ok {
			order = append(order, a.Group)
		}
		groups[a.Group] = append(groups[a.Group], a)
	}
	sort.Strings(order)

	tmpl.ExecuteTemplate(w, "actors.html", map[string]interface{}{
		"Groups": groups,
		"Order":  order,
	})
}

// ---------- 工具函数 ----------

func nullStr(s sql.NullString) string {
	if s.Valid {
		return s.String
	}
	return ""
}

func firstLetterGroup(name string) string {
	if name == "" {
		return "#"
	}
	// ★ 按 rune 取首字符：原来 rune(name[0]) 取的是首「字节」，中文会得到 0xE8
	r, _ := utf8.DecodeRuneInString(name)

	switch {
	case r >= 'A' && r <= 'Z':
		return string(r)
	case r >= 'a' && r <= 'z':
		return strings.ToUpper(string(r))
	case r >= '0' && r <= '9':
		return "0"
	}

	// ★ 只有汉字开头才走拼音；#、[、(、空格、假名等一律归 "#"，
	//   不让 go-pinyin 跳过符号按后面的汉字算首字母
	if !unicode.Is(unicode.Han, r) {
		return "#"
	}

	// ★ 只把首字符交给 go-pinyin，结果确定、不依赖库对非汉字的行为
	args := pinyin.NewArgs()
	args.Style = pinyin.FirstLetter
	res := pinyin.Pinyin(string(r), args)
	if len(res) > 0 && len(res[0]) > 0 {
		up := strings.ToUpper(res[0][0])
		if up >= "A" && up <= "Z" {
			return up
		}
	}
	return "#"
}
func groupOrderKey(g string) int {
	if g == "0" {
		return 0
	}
	if len(g) == 1 && g[0] >= 'A' && g[0] <= 'Z' {
		return int(g[0]-'A') + 1
	}
	return 27
}
