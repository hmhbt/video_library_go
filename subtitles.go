package main

import (
	"fmt"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
)

// 字幕扩展名：用户规则「视频完整文件名(不含扩展名) + 语言代码 + [可选标记] + 扩展名」
var subtitleExtensions = map[string]bool{
	".srt": true, ".vtt": true, ".ass": true, ".ssa": true,
}

// 语言段形如 zh / en / ja / zh-Hans / zh-Hant / pt-BR
var reLangTag = regexp.MustCompile(`^[a-z]{2,3}(-[A-Za-z]{2,8})?$`)

// SubtitleTrack 一条字幕轨。Path 是本地绝对路径，绝不输出到 JSON / 模板。
type SubtitleTrack struct {
	URL      string `json:"url"`
	Label    string `json:"label"`
	Language string `json:"language"`
	Format   string `json:"format"` // vtt / srt / ass / ssa
	Default  bool   `json:"default"`
	Path     string `json:"-"`
}

// 扫描期收集：目录 → 该目录下的字幕文件名（稀疏，只有 1/3 目录有条目）
var (
	pendingSubtitles   = make(map[string][]string)
	pendingSubtitlesMu sync.Mutex
)

func langLabel(lang string) string {
	switch strings.ToLower(lang) {
	case "":
		return "Undefined"
	case "zh":
		return "中文"
	case "zh-hans", "zh-cn":
		return "简体中文"
	case "zh-hant", "zh-tw":
		return "繁体中文"
	case "en":
		return "English"
	case "ja":
		return "日本語"
	case "ko":
		return "한국어"
	default:
		return lang
	}
}

// parseSubtitleName: 用「视频完整文件名去扩展名」或 getBaseName 后的短名做前缀，
// 解析出语言 + 标记。两个前缀都试，兼容字幕名带 / 不带 -FHD 后缀的情况。
func parseSubtitleName(file, videoStem string) (SubtitleTrack, bool) {
	ext := strings.ToLower(filepath.Ext(file))
	if !subtitleExtensions[ext] {
		return SubtitleTrack{}, false
	}
	stem := strings.TrimSuffix(file, filepath.Ext(file))
	if !strings.HasPrefix(stem, videoStem) {
		return SubtitleTrack{}, false
	}
	rest := strings.TrimPrefix(stem, videoStem)
	if rest != "" && !strings.HasPrefix(rest, ".") {
		return SubtitleTrack{}, false // 防止 "Movie (2024) Extra.srt" 误匹配
	}
	rest = strings.TrimPrefix(rest, ".")

	var lang string
	var markers []string
	if rest != "" {
		segs := strings.Split(rest, ".")
		if reLangTag.MatchString(segs[0]) {
			lang = segs[0]
			markers = segs[1:]
		} else {
			// 无语言段但有标记，如 Movie.default.srt
			markers = segs
		}
	}

	isDefault := false
	for _, m := range markers {
		if strings.EqualFold(m, "default") {
			isDefault = true
		}
	}
	label := langLabel(lang)
	if len(markers) > 0 {
		label += " (" + strings.Join(markers, ", ") + ")"
	}

	return SubtitleTrack{
		Label:    label,
		Language: lang,
		Format:   strings.TrimPrefix(ext, "."),
		Default:  isDefault,
		Path:     file, // linkSubtitles 里补成绝对路径
	}, true
}

// linkSubtitles: 扫描结束后一次性关联，只遍历存在字幕的目录，零额外 os.Stat。
// 必须在 buildDirIndex() 之后、buildDerivedFields() 之前调用。
func linkSubtitles() {
	pendingSubtitlesMu.Lock()
	snapshot := pendingSubtitles
	pendingSubtitles = make(map[string][]string)
	pendingSubtitlesMu.Unlock()

	dirs := make([]string, 0, len(snapshot))
	for d := range snapshot {
		dirs = append(dirs, d)
	}
	sort.Strings(dirs) // 确定序，重启不漂移

	dataLock.Lock()
	defer dataLock.Unlock()
	dirIndexMu.RLock()
	defer dirIndexMu.RUnlock()

	n := 0
	for _, dir := range dirs {
		files := snapshot[dir]
		sort.Strings(files)
		infos := dirIndex[dir]
		if len(infos) == 0 {
			warnf("linkSubtitles: %s 下有字幕但没找到视频", dir)
			continue
		}
		for _, info := range infos {
			// ★ 用「完整文件名去扩展名」，不经过 getBaseName（它会剥 -FHD/pl）
			full := strings.TrimSuffix(
				filepath.Base(info.FilePath), filepath.Ext(info.FilePath))

			var tracks []SubtitleTrack
			for _, f := range files {
				for _, prefix := range []string{full, info.BaseName} {
					if t, ok := parseSubtitleName(f, prefix); ok {
						t.Path = filepath.Join(dir, f)
						tracks = append(tracks, t)
						break // 同一文件只归一次
					}
				}
			}
			// 字典序已由 sort.Strings(files) 保证，Default 单独给播放器用
			for i := range tracks {
				tracks[i].URL = fmt.Sprintf(
					"/subtitle/%s/%d", url.PathEscape(info.BaseName), i)
			}
			info.Subtitles = tracks
			n += len(tracks)
		}
	}
	infof("关联字幕 %d 条（涉及 %d 个目录）", n, len(dirs))
}

// srtToVTT: srt → WebVTT，供浏览器 <track> 直接加载。
// 只处理 UTF-8 / UTF-8 BOM；GBK 见正文「两个取舍」。
func srtToVTT(b []byte) string {
	s := strings.TrimPrefix(string(b), "\uFEFF")
	s = strings.ReplaceAll(s, "\r\n", "\n")
	lines := strings.Split(s, "\n")
	out := make([]string, 0, len(lines))
	for _, l := range lines {
		trimmed := strings.TrimSpace(l)
		// 丢掉 SRT 的纯数字序号行
		if trimmed != "" && strings.Trim(trimmed, "0123456789") == "" {
			continue
		}
		if strings.Contains(l, "-->") {
			l = strings.ReplaceAll(l, ",", ".") // 00:00:01,000 → 00:00:01.000
		}
		out = append(out, l)
	}
	return "WEBVTT\n\n" + strings.Join(out, "\n")
}

// GET /subtitle/{baseName}/{index}
func handleSubtitle(w http.ResponseWriter, r *http.Request) {
	rest := strings.Trim(strings.TrimPrefix(r.URL.Path, "/subtitle/"), "/")
	parts := strings.SplitN(rest, "/", 2)
	if len(parts) != 2 {
		http.NotFound(w, r)
		return
	}
	bn, err := url.PathUnescape(parts[0])
	if err != nil || bn == "" {
		http.NotFound(w, r)
		return
	}
	i, err := strconv.Atoi(parts[1])
	if err != nil || i < 0 {
		http.NotFound(w, r)
		return
	}

	vbnLock.RLock()
	target := videoByBaseName[bn]
	vbnLock.RUnlock()
	if target == nil || i >= len(target.Subtitles) {
		http.NotFound(w, r) // 无字幕的片子直接 404，不生成占位
		return
	}

	tr := target.Subtitles[i]
	if tr.Path == "" {
		http.NotFound(w, r)
		return
	}

	switch tr.Format {
	case "srt", "ssa":
		data, err := os.ReadFile(tr.Path)
		if err != nil {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "text/vtt; charset=utf-8")
		_, _ = w.Write([]byte(srtToVTT(data)))
	case "vtt":
		w.Header().Set("Content-Type", "text/vtt; charset=utf-8")
		http.ServeFile(w, r, tr.Path)
	default: // ass：直出，浏览器 <track> 不认，播放器阶段单独处理
		w.Header().Set("Content-Type", "text/x-ssa; charset=utf-8")
		http.ServeFile(w, r, tr.Path)
	}
}
