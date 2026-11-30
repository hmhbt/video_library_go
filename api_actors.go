package main

import (
	"database/sql"
	"encoding/json"
	"net/http"
	"strconv"
	"strings"
)

// GET /api/actors → 演员总览 JSON
// 与 handleActorsList 共用同一套封面子查询（确定序、重启不漂移）
func handleAPIActors(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q")) // ★ 可选名字子串过滤；空 = 全量
	type actorItem struct {
		ID         int64  `json:"id"`
		Name       string `json:"name"`
		ImageURL   string `json:"image_url"`
		VideoCount int    `json:"video_count"`
		Group      string `json:"group"`
	}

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
		errorf("[apiActors] 查询失败: %v", err)
		http.Error(w, "数据库查询失败", 500)
		return
	}
	defer rows.Close()

	list := make([]actorItem, 0)
	for rows.Next() {
		var a actorItem
		if err := rows.Scan(&a.ID, &a.Name, &a.ImageURL, &a.VideoCount); err != nil {
			continue
		}
		if !matchNameQuery(a.Name, q) {
			continue
		}
		a.Group = firstLetterGroup(a.Name) // 复用 actors.go 已有函数
		list = append(list, a)
	}
	if err := rows.Err(); err != nil {
		errorf("[apiActors] 迭代失败: %v", err)
	}

	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	if err := json.NewEncoder(w).Encode(list); err != nil {
		errorf("[apiActors] 编码失败: %v", err)
	}
}

// GET /api/actors/{id} → 演员作品墙 JSON
func handleAPIActorDetail(w http.ResponseWriter, r *http.Request) {
	rest := strings.Trim(strings.TrimPrefix(r.URL.Path, "/api/actors/"), "/")
	id, err := strconv.ParseInt(rest, 10, 64)
	if err != nil || id <= 0 {
		http.Error(w, "无效ID", 400)
		return
	}

	var name sql.NullString
	if err := db.QueryRow("SELECT name FROM actors WHERE id = ?", id).Scan(&name); err != nil {
		if err == sql.ErrNoRows {
			http.Error(w, "演员不存在", 404)
			return
		}
		http.Error(w, "数据库错误", 500)
		return
	}

	var cover sql.NullString
	_ = db.QueryRow(
		`SELECT thumb FROM video_actors
		  WHERE actor_id = ? AND thumb <> ''
		  ORDER BY video_basename DESC LIMIT 1`, id).Scan(&cover)

	rows, err := db.Query(
		`SELECT video_basename FROM video_actors WHERE actor_id = ? ORDER BY video_basename`, id)
	if err != nil {
		http.Error(w, "数据库查询失败", 500)
		return
	}

	basenames := make([]string, 0)
	for rows.Next() {
		var bn string
		if rows.Scan(&bn) == nil {
			basenames = append(basenames, bn)
		}
	}
	if err := rows.Err(); err != nil {
		errorf("[apiActorDetail] 迭代失败: %v", err)
	}
	// ★ 显式归还唯一连接，不靠函数返回时的 defer（和刚修的 series.go 同一原则）
	if err := rows.Close(); err != nil {
		warnf("[apiActorDetail] rows.Close 失败: %v", err)
	}

	// 之后只查内存，零 DB 调用 → 单连接下不会自锁
	videos := make([]VideoInfo, 0, len(basenames))
	vbnLock.RLock()
	for _, bn := range basenames {
		if v := videoByBaseName[bn]; v != nil {
			videos = append(videos, *v) // 值拷贝，脱离锁后再编码
		}
	}
	vbnLock.RUnlock()

	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	if err := json.NewEncoder(w).Encode(map[string]interface{}{
		"name":      nullStr(name),
		"image_url": nullStr(cover),
		"videos":    videos,
	}); err != nil {
		errorf("[apiActorDetail] 编码失败 id=%d: %v", id, err)
	}
}
