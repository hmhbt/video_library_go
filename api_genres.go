package main

import (
	"encoding/json"
	"net/http"
	"net/url"
	"strconv"
	"strings"
)

// 共用：数组用 make(...,0) 保证非 null，Content-Type 统一
func writeJSON(w http.ResponseWriter, v interface{}) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	if err := json.NewEncoder(w).Encode(v); err != nil {
		errorf("[writeJSON] 编码失败: %v", err)
	}
}

// GET /api/genres → 类别总览（复用 queryAllGenres）
func handleAPIGenres(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q")) // ★ 可选名字子串过滤；空 = 全量
	list := queryAllGenres()
	out := make([]map[string]interface{}, 0, len(list))
	for _, g := range list {
		if !matchNameQuery(g.Name, q) {
			continue
		}
		out = append(out, map[string]interface{}{
			"name":        g.Name,
			"video_count": g.Count,
			"cover_url":   g.Fanart,                 // /fanart/{bn} 或 /static/nofanart.jpg
			"group":       firstLetterGroup(g.Name), // ★ 首字母（拼音），供右侧 A-Z 栏定位
		})
	}
	writeJSON(w, out)
}

// GET /api/genres/{name} → 该类别作品列表（服务端真分页）
func handleAPIGenreDetail(w http.ResponseWriter, r *http.Request) {
	rest := strings.Trim(strings.TrimPrefix(r.URL.Path, "/api/genres/"), "/")
	name, err := url.PathUnescape(rest)
	if err != nil || name == "" {
		http.NotFound(w, r)
		return
	}

	videos := queryVideosByGenre(name) // []GenrePageItem，已按 video_basename 稳定排序
	out := make([]VideoInfo, 0, len(videos))
	vbnLock.RLock()
	for _, v := range videos {
		if info := videoByBaseName[v.BaseName]; info != nil {
			out = append(out, *info) // 值拷贝，脱离锁后编码
		}
	}
	vbnLock.RUnlock()

	total := len(out)
	perPage, _ := strconv.Atoi(r.URL.Query().Get("per_page"))
	if perPage <= 0 {
		// ★ 旧客户端没传 → 全量兼容；仍补齐分页字段
		writeJSON(w, map[string]interface{}{
			"name":        name,
			"videos":      out,
			"total":       total,
			"page":        1,
			"per_page":    total,
			"total_pages": 1,
		})
		return
	}
	if perPage > 200 {
		perPage = 200
	}
	totalPages := (total + perPage - 1) / perPage
	if totalPages < 1 {
		totalPages = 1
	}
	page, _ := strconv.Atoi(r.URL.Query().Get("page"))
	if page < 1 {
		page = 1
	}
	if page > totalPages {
		page = totalPages
	}
	start := (page - 1) * perPage
	if start > total {
		start = total
	}
	end := start + perPage
	if end > total {
		end = total
	}

	writeJSON(w, map[string]interface{}{
		"name":        name,
		"videos":      out[start:end],
		"total":       total,
		"page":        page,
		"per_page":    perPage,
		"total_pages": totalPages,
	})
}
