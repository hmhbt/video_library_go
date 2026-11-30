package main

import (
	"context"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"

	_ "modernc.org/sqlite"
)

var (
	// IP 冷却：同 IP 10分钟内只接受一次计数
	playCooldown     = make(map[string]time.Time)
	playCooldownLock sync.RWMutex
)

const playCooldownDuration = 10 * time.Minute

// isTrustedProxy：直连来源是否在 config.yaml 的 server.trusted_proxies 里。
// 填的是「后端看到的 RemoteAddr 的 IP」，即网关的内网口地址，不是域名、不是公网 IP、不是 CIDR。
func isTrustedProxy(host string) bool {
	if appConfig == nil {
		return false
	}
	for _, p := range appConfig.Server.TrustedProxies {
		if strings.TrimSpace(p) == host {
			return true
		}
	}
	return false
}

// clientIP 取真实客户端 IP（兼容反向代理）
// 仅当直连来源是可信反代时才采信 X-Real-IP / XFF；
// 否则公网客户端伪造一个头就能绕过 10 分钟冷却。
func clientIP(r *http.Request) string {
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		host = r.RemoteAddr
	}
	if isTrustedProxy(host) {
		// 优先 X-Real-IP：nginx 用 $remote_addr 覆盖写入，最可信
		if v := strings.TrimSpace(r.Header.Get("X-Real-IP")); net.ParseIP(v) != nil {
			return v
		}
		// 兜底 XFF，取最左一段；ParseIP 校验挡掉非 IP 字符串
		if xff := r.Header.Get("X-Forwarded-For"); xff != "" {
			first := strings.TrimSpace(strings.Split(xff, ",")[0])
			if net.ParseIP(first) != nil {
				return first
			}
		}
	}
	return host
}

// incrementPlayCount IP 冷却后 +1
func incrementPlayCount(baseName, ip string) {
	key := ip + "|" + baseName
	now := time.Now()

	playCooldownLock.Lock()
	// 惰性回收过期条目，避免 map 只增不减（量小，每次写扫一遍足够）
	for k, t := range playCooldown {
		if now.Sub(t) >= playCooldownDuration {
			delete(playCooldown, k)
		}
	}
	if t, ok := playCooldown[key]; ok && now.Sub(t) < playCooldownDuration {
		playCooldownLock.Unlock()
		return
	}
	playCooldown[key] = now
	playCooldownLock.Unlock()

	// 异步写 DB；加超时避免单连接排队时 goroutine 无限堆积
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		_, err := db.ExecContext(ctx, `
            INSERT INTO play_stats (video_basename, play_count, last_played)
            VALUES (?, 1, CURRENT_TIMESTAMP)
            ON CONFLICT(video_basename) DO UPDATE SET
                play_count = play_count + 1,
                last_played = CURRENT_TIMESTAMP
        `, baseName)
		if err != nil {
			errorf("播放计数失败 %s: %v", baseName, err)
		}
	}()
}
