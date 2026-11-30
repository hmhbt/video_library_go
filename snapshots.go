package main

import (
	"sort"
	"sync"
)

// 启动期一次性构建的全量有序快照。
// main() 在 ListenAndServe 之前赋值，之后只读；handler 只取切片头，底层数组永不改。
var (
	sortedByTime      []*VideoInfo
	sortedByName      []*VideoInfo
	sortedSnapshotsMu sync.RWMutex
)

// 比较函数必须与改前 handleAPI 的 sort.Slice 完全一致（含 FilePath 终极兜底），
// 否则「全序 → 过滤子集」不再等价，会翻页漂移。
func lessByTime(a, b *VideoInfo) bool {
	if !a.ModTime.Equal(b.ModTime) {
		return a.ModTime.After(b.ModTime)
	}
	if a.BaseName != b.BaseName {
		return a.BaseName < b.BaseName
	}
	return a.FilePath < b.FilePath
}

func lessByName(a, b *VideoInfo) bool {
	if a.BaseNameLower != b.BaseNameLower {
		return a.BaseNameLower < b.BaseNameLower
	}
	if a.BaseName != b.BaseName {
		return a.BaseName < b.BaseName
	}
	return a.FilePath < b.FilePath
}

// buildSortedSnapshots: 在 main() 所有会写 VideoInfo 的启动步骤之后调用一次。
// 只保留有效条目（与 handleAPI / totalVideos 同一口径）。
func buildSortedSnapshots() {
	dataLock.RLock()
	base := make([]*VideoInfo, 0, len(videoData))
	for _, info := range videoData {
		if info.VideoPath != "" && info.PosterPath != "" {
			base = append(base, info)
		}
	}
	dataLock.RUnlock()

	byTime := append([]*VideoInfo(nil), base...)
	sort.Slice(byTime, func(i, j int) bool { return lessByTime(byTime[i], byTime[j]) })

	byName := append([]*VideoInfo(nil), base...)
	sort.Slice(byName, func(i, j int) bool { return lessByName(byName[i], byName[j]) })

	sortedSnapshotsMu.Lock()
	sortedByTime = byTime
	sortedByName = byName
	sortedSnapshotsMu.Unlock()
	infof("预排序快照构建完成，time=%d name=%d", len(byTime), len(byName))
}
