package main

import (
	"database/sql"
	"net/url"
	"sort"
	"strings"
)

// SimilarVideo 相似视频结构，用于详情页"相似推荐"区块
type SimilarVideo struct {
	BaseName   string
	Title      string
	PosterPath string
	DetailPath string
}

// splitGenres 把各种标签拆成 []string
func splitGenres(g string) []string {
	g = strings.TrimSpace(g)
	if g == "" {
		return nil
	}
	// 统一分隔符：逗号 → 顿号
	g = strings.ReplaceAll(g, ",", "、")
	parts := strings.Split(g, "、")
	var out []string
	for _, p := range parts {
		p = strings.TrimSpace(p)
		if p != "" {
			out = append(out, p)
		}
	}
	return out
}

// ensureGenre 插入类型，不存在则创建，返回 ID
func ensureGenre(name string) int64 {
	name = strings.TrimSpace(name)
	if name == "" {
		return 0
	}

	// 用 RETURNING id
	row := db.QueryRow(`INSERT OR IGNORE INTO genres (name) VALUES (?) RETURNING id`, name)
	var id int64
	if err := row.Scan(&id); err == nil && id > 0 {
		return id
	}

	// INSERT OR IGNORE 被忽略（已存在），查询现有 ID
	if err := db.QueryRow(`SELECT id FROM genres WHERE name = ?`, name).Scan(&id); err != nil {
		errorf("ensureGenre: 查询失败 name=%s err=%v", name, err)
		return 0
	}
	return id
}

// rebuildGenreLinks 清掉旧关联，写入新关联
func rebuildGenreLinks(baseName string, genres []string) {
	if _, err := db.Exec(`DELETE FROM video_genres WHERE video_basename = ?`, baseName); err != nil {
		errorf("rebuildGenreLinks: DELETE失败 base=%s err=%v", baseName, err)
		return
	}
	for _, g := range genres {
		gid := ensureGenre(g)
		if gid == 0 {
			continue
		}
		if _, err := db.Exec(
			`INSERT OR IGNORE INTO video_genres (video_basename, genre_id) VALUES (?, ?)`,
			baseName, gid); err != nil {
			errorf("rebuildGenreLinks: INSERT失败 base=%s genre=%d err=%v", baseName, gid, err)
		}
	}
}

// querySimilarVideos 按 genre 交集找相似，共同标签越多越靠前
func querySimilarVideos(baseName string, limit int) []SimilarVideo {
	if limit <= 0 {
		limit = 24
	}
	rows, err := db.Query(`
		WITH my_genres AS (
			SELECT genre_id FROM video_genres WHERE video_basename = ?
		)
		SELECT vg.video_basename,
			   COUNT(vg.genre_id) AS common_count
		FROM video_genres vg
		INNER JOIN my_genres mg ON vg.genre_id = mg.genre_id
		WHERE vg.video_basename != ?
		GROUP BY vg.video_basename
		ORDER BY common_count DESC, vg.video_basename
		LIMIT ?`,
		baseName, baseName, limit)
	if err != nil {
		errorf("查询相似视频失败: %v", err)
		return nil
	}
	defer rows.Close()

	var results []SimilarVideo
	for rows.Next() {
		var bn string
		var common int
		if err := rows.Scan(&bn, &common); err != nil {
			continue
		}

		// ★ 用反向索引 O(1) 查找
		vbnLock.RLock()
		matched, ok := videoByBaseName[bn]
		vbnLock.RUnlock()

		if !ok {
			continue
		}

		results = append(results, SimilarVideo{
			BaseName:   matched.BaseName,
			Title:      matched.Title,
			PosterPath: matched.PosterPath,
			DetailPath: "/detail/" + url.PathEscape(matched.BaseName),
		})
	}
	return results
}

// GenreCardInfo genres.html 里一张卡片所需的数据
type GenreCardInfo struct {
	Name   string // 类别名（也是路由参数）
	Count  int    // 该类别下视频数量
	Fanart string // 该类别下第一个视频的 fanart，用于卡片背景
	Link   string // 跳转链接 /genre/{Name}
	Group  string // ★ 首字母（0 / A-Z / #），供右侧字母条过滤
}

// GenrePageItem genre.html 里一个视频卡片
type GenrePageItem struct {
	BaseName   string
	Title      string
	PosterPath string
	DetailPath string
}

// queryAllGenres 查所有类别及其：数量、第一个视频的 fanart
func queryAllGenres() []GenreCardInfo {
	debugf("queryAllGenres: 开始")

	rows, err := db.Query(`
		SELECT g.name,
		       COUNT(vg.video_basename) AS cnt,
		       (
		           SELECT vg2.video_basename
		           FROM video_genres vg2
		           WHERE vg2.genre_id = g.id
		           ORDER BY vg2.video_basename
		           LIMIT 1
		       ) AS first_bn
		FROM genres g
		LEFT JOIN video_genres vg ON g.id = vg.genre_id
		GROUP BY g.id, g.name
		HAVING cnt > 0
		ORDER BY g.name
	`)
	if err != nil {
		errorf("queryAllGenres: SQL 失败: %v", err)
		return nil
	}
	defer rows.Close()

	// ★ 全程持锁一次，避免循环里反复加锁
	vbnLock.RLock()
	defer vbnLock.RUnlock()

	var list []GenreCardInfo
	for rows.Next() {
		var gi GenreCardInfo
		var firstBN sql.NullString
		if err := rows.Scan(&gi.Name, &gi.Count, &firstBN); err != nil {
			errorf("queryAllGenres: Scan 失败: %v", err)
			continue
		}
		gi.Link = "/genre/" + url.PathEscape(gi.Name)
		gi.Group = firstLetterGroup(gi.Name)
		if firstBN.Valid {
			if v, ok := videoByBaseName[firstBN.String]; ok {
				gi.Fanart = v.FanartPath
			}
		}
		list = append(list, gi)
	}
	if err := rows.Err(); err != nil {
		errorf("queryAllGenres: rows.Err: %v", err)
	}

	debugf("queryAllGenres: 返回 %d 个类别", len(list))
	sort.SliceStable(list, func(i, j int) bool {
		ki, kj := groupOrderKey(list[i].Group), groupOrderKey(list[j].Group)
		if ki != kj {
			return ki < kj
		}
		return list[i].Name < list[j].Name
	})
	return list
}

// queryVideosByGenre 查某个类别下所有视频
func queryVideosByGenre(genreName string) []GenrePageItem {
	var gid int64
	if err := db.QueryRow(`SELECT id FROM genres WHERE name = ?`, genreName).Scan(&gid); err != nil {
		warnf("queryVideosByGenre: 类别不存在 %q: %v", genreName, err)
		return nil
	}

	rows, err := db.Query(`
		SELECT vg.video_basename
		FROM video_genres vg
		WHERE vg.genre_id = ?
		ORDER BY vg.video_basename
	`, gid)
	if err != nil {
		errorf("queryVideosByGenre: 查询失败: %v", err)
		return nil
	}
	defer rows.Close()

	var basenames []string
	for rows.Next() {
		var bn string
		if rows.Scan(&bn) == nil {
			basenames = append(basenames, bn)
		}
	}

	vbnLock.RLock()
	defer vbnLock.RUnlock()

	var results []GenrePageItem
	for _, bn := range basenames {
		v, ok := videoByBaseName[bn]
		if !ok {
			continue
		}
		results = append(results, GenrePageItem{
			BaseName:   v.BaseName,
			Title:      v.Title,
			PosterPath: v.PosterPath,
			DetailPath: "/detail/" + url.PathEscape(v.BaseName),
		})
	}
	return results
}
