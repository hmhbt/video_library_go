package main

import (
	"encoding/json"
	"net/http"
	"net/url"
	"strings"
)

// GET /api/videos/{baseName} → 单个 VideoDto
func handleAPIVideoDetail(w http.ResponseWriter, r *http.Request) {
	rest := strings.Trim(strings.TrimPrefix(r.URL.Path, "/api/videos/"), "/")
	decoded, err := url.PathUnescape(rest)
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

	v := *target // 值拷贝

	// 顺手填 play_count，与 handleAPI 行为一致
	var cnt int
	if err := db.QueryRow(
		`SELECT play_count FROM play_stats WHERE video_basename = ?`, v.BaseName).Scan(&cnt); err == nil {
		v.PlayCount = cnt
	}

	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	if err := json.NewEncoder(w).Encode(v); err != nil {
		errorf("[apiVideoDetail] 编码失败 %s: %v", decoded, err)
	}
}
