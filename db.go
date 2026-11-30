package main

import (
	"database/sql"
	"fmt"
	"log"
	"net/url"
	"strings"

	_ "modernc.org/sqlite"
)

var db *sql.DB

func initDB() {
	// DSN：file: 前缀 + _pragma 参数；每个新连接打开时各执行一次 PRAGMA
	dbPath := appConfig.Database.Path
	if dbPath == "" {
		dbPath = "library.db"
	}
	dsn := "file:" + dbPath + "?" +
		"_pragma=journal_mode(WAL)&" + // WAL 模式，读写不互相阻塞
		"_pragma=busy_timeout(5000)&" + // 锁等待 5 秒，不立即失败
		"_pragma=synchronous(NORMAL)&" + // WAL 下 NORMAL 安全且更快
		"_pragma=foreign_keys(ON)&" + // 启用外键约束
		"_pragma=temp_store(MEMORY)&" + // 临时表放内存
		"_txlock=immediate" // 事务开始就抢写锁，避免升级锁时 SQLITE_BUSY

	var err error
	db, err = sql.Open("sqlite", dsn)
	if err != nil {
		log.Fatal("数据库打开失败: ", err)
	}

	// WAL + 单写者：主动限制 1 连接，避免并发写触发 SQLITE_BUSY。
	// 驱动本身支持多连接（FULLMUTEX），日后若要提升并发读可放宽到 2~4，
	// 但需配合 busy_timeout 与写事务串行化。
	db.SetMaxOpenConns(1)
	db.SetMaxIdleConns(1)

	if err := db.Ping(); err != nil {
		log.Fatal("数据库 Ping 失败: ", err)
	}

	createSchema()
	infof("数据库初始化完成")
}

func createSchema() {
	// ★ 所有 DROP 放进切片，统一错误处理
	dropStmts := []string{
		`DROP TABLE IF EXISTS video_actors`,
		`DROP TABLE IF EXISTS actors`,
		`DROP TABLE IF EXISTS video_genres`,
		`DROP TABLE IF EXISTS genres`,
		`DROP TABLE IF EXISTS video_series`,
		`DROP TABLE IF EXISTS series`,
	}
	for _, s := range dropStmts {
		if _, err := db.Exec(s); err != nil {
			warnf("删除旧表失败: %v SQL: %s", err, s)
		}
	}

	// ★ 每条 CREATE TABLE 单独 Exec，避免驱动只执行第一条的问题
	stmts := []string{
		`CREATE TABLE actors (
			id    INTEGER PRIMARY KEY AUTOINCREMENT,
			name  TEXT UNIQUE NOT NULL,
			pinyin_initial TEXT DEFAULT '',
			thumb TEXT DEFAULT ''
		)`,
		`CREATE TABLE video_actors (
			video_basename TEXT NOT NULL,
			actor_id   INTEGER NOT NULL,
			role       TEXT DEFAULT '',
			thumb      TEXT DEFAULT '',
			PRIMARY KEY (video_basename, actor_id),
			FOREIGN KEY (actor_id) REFERENCES actors(id) ON DELETE CASCADE
		)`,
		`CREATE INDEX idx_va_actor ON video_actors(actor_id)`,
		`CREATE INDEX idx_va_video ON video_actors(video_basename)`,

		// ★ genres 相关，单独 Exec 确保执行
		`CREATE TABLE genres (
			id    INTEGER PRIMARY KEY AUTOINCREMENT,
			name  TEXT UNIQUE NOT NULL
		)`,
		`CREATE TABLE video_genres (
			video_basename TEXT NOT NULL,
			genre_id   INTEGER NOT NULL,
			PRIMARY KEY (video_basename, genre_id),
			FOREIGN KEY (genre_id) REFERENCES genres(id) ON DELETE CASCADE
		)`,
		`CREATE INDEX idx_vg_genre ON video_genres(genre_id)`,
		`CREATE INDEX idx_vg_video ON video_genres(video_basename)`,
		// series 相关（编号前缀分类）
		`CREATE TABLE series (
			id    INTEGER PRIMARY KEY AUTOINCREMENT,
			name  TEXT UNIQUE NOT NULL
		)`,
		`CREATE TABLE video_series (
			video_basename TEXT NOT NULL,
			series_id      INTEGER NOT NULL,
			PRIMARY KEY (video_basename, series_id),
			FOREIGN KEY (series_id) REFERENCES series(id) ON DELETE CASCADE
		)`,
		`CREATE INDEX idx_vs_series ON video_series(series_id)`,
		`CREATE INDEX idx_vs_video ON video_series(video_basename)`,
	}

	for _, s := range stmts {
		if _, err := db.Exec(s); err != nil {
			log.Fatalf("建表失败: %v\nSQL: %s", err, s)
		}
	}

	// 播放统计play_stats建表
	if _, err := db.Exec(`
			CREATE TABLE IF NOT EXISTS play_stats (
				video_basename TEXT PRIMARY KEY,
				play_count     INTEGER NOT NULL DEFAULT 0,
				last_played    DATETIME DEFAULT CURRENT_TIMESTAMP
			)
	`); err != nil {
		log.Fatalf("创建 play_stats 表失败: %v", err)
	}
}

// 事务版（实时更新视频）
// ensureActorWithinTx: 在事务内"插入或查询"演员，返回 ID
// 关键点：INSERT OR IGNORE ... RETURNING 在冲突时不返回行
// 所以必须用"先 RETURNING 尝试，没拿到再 SELECT"的两步法
func ensureActorWithinTx(tx *sql.Tx, name string) int64 {
	if name == "" {
		return 0
	}

	// 第一步：尝试插入并 RETURNING id
	row := tx.QueryRow(
		`INSERT OR IGNORE INTO actors (name, pinyin_initial) VALUES (?, ?) RETURNING id`,
		name, "",
	)
	var id int64
	if err := row.Scan(&id); err == nil {
		return id // 插入成功，拿到新 ID
	}

	// 第二步：INSERT OR IGNORE 被忽略（name 已存在），查询现有 ID
	if err := tx.QueryRow(`SELECT id FROM actors WHERE name = ?`, name).Scan(&id); err != nil {
		errorf("[ensureActorWithinTx] 查询失败 name=%s: %v", name, err)
		return 0
	}
	return id
}

// rebuildActorLinks: 开一个事务，批量处理一个视频的所有演员关联
// 整个函数只用这一个 tx，绝不再调 db.Begin() 或 db.Exec()
func rebuildActorLinks(baseName string, actorInfos []ActorInfo) {
	// 1. 开事务（_txlock=immediate 已在 DSN 里设置，BEGIN 立刻抢写锁）
	tx, err := db.Begin()
	if err != nil {
		errorf("[rebuildActorLinks] 开启事务失败: %v", err)
		return
	}
	// defer Rollback：万一 panic 或中途 return，自动回滚释放连接
	defer tx.Rollback()

	// 2. 清除旧的关联（走 tx，不走 db）
	if _, err := tx.Exec(`DELETE FROM video_actors WHERE video_basename = ?`, baseName); err != nil {
		errorf("[rebuildActorLinks] 清除旧关联失败: %v", err)
		return
	}

	// 3. 逐个处理演员，全部走 tx
	for _, a := range actorInfos {
		if strings.TrimSpace(a.Name) == "" {
			continue
		}
		actorID := ensureActorWithinTx(tx, a.Name)
		if actorID == 0 {
			continue
		}

		thumbURL := ""
		switch {
		case strings.HasPrefix(a.ThumbPath, "http://"),
			strings.HasPrefix(a.ThumbPath, "https://"):
			thumbURL = a.ThumbPath // 远程图直出
		case a.ThumbPath != "":
			thumbURL = fmt.Sprintf("/actor-thumb/%s/%s",
				url.PathEscape(baseName), url.PathEscape(a.Name))
		}

		if _, err := tx.Exec(
			`INSERT INTO video_actors (video_basename, actor_id, role, thumb)
         VALUES (?, ?, ?, ?)
         ON CONFLICT(video_basename, actor_id) DO UPDATE SET
             role = excluded.role, thumb = excluded.thumb`,
			baseName, actorID, a.Role, thumbURL,
		); err != nil {
			errorf("[rebuildActorLinks] 写入关联失败: %v", err)
			return
		}
	}

	if err := tx.Commit(); err != nil {
		errorf("[rebuildActorLinks] 提交事务失败: %v", err)
		return
	}
}
