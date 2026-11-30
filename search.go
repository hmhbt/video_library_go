package main

import "strings"

// matchNameQuery: 与 /api/videos?q= 一致的「名字子串」匹配。
// q 为空返回 true —— 不带 q 的旧调用原样返回全量，保证向后兼容。
// 供 /api/genres、/api/series、/api/actors 三个总览搜索复用。
func matchNameQuery(name, q string) bool {
	q = strings.ToLower(strings.TrimSpace(q))
	if q == "" {
		return true
	}
	return strings.Contains(strings.ToLower(name), q)
}
