package main

import (
	"net/http"
	"net/url"
	"strconv"
	"strings"
)

// GET /api/series → 系列总览（复用 queryAllSeries）
func handleAPISeries(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q")) // ★ 可选名字子串过滤；空 = 全量
	list := queryAllSeries()
	out := make([]map[string]interface{}, 0, len(list))
	for _, s := range list {
		if !matchNameQuery(s.Name, q) {
			continue
		}
		out = append(out, map[string]interface{}{
			"name":        s.Name,
			"video_count": s.Count,
			"cover_url":   s.Thumb,                  // 上轮修过回退：无 fanart 会落到 /poster/
			"group":       firstLetterGroup(s.Name), // ★ 首字母（拼音），供右侧 A-Z 栏定位
		})
	}
	writeJSON(w, out)
}

// GET /api/series/{name} → 该系列作品列表（复用 queryVideosBySeries）
// GET /api/series/{name} → 该系列作品列表（服务端真分页）
func handleAPISeriesDetail(w http.ResponseWriter, r *http.Request) {
	rest := strings.Trim(strings.TrimPrefix(r.URL.Path, "/api/series/"), "/")
	name, err := url.PathUnescape(rest)
	if err != nil || name == "" {
		http.NotFound(w, r)
		return
	}

	videos := queryVideosBySeries(name) // []SeriesPageItem，已按 video_basename 稳定排序
	out := make([]VideoInfo, 0, len(videos))
	vbnLock.RLock()
	for _, v := range videos {
		if info := videoByBaseName[v.BaseName]; info != nil {
			out = append(out, *info)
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
