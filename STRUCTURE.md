## 文件结构

```
video_library_go\
├── actors\
│   └── xxx(填写演员名)\
│       └── folder.webp
├── static\
│   ├── css\
│   │   └── bootstrap.min.css
│   ├── js\
│   │   └── bootstrap.bundle.min.js
│   ├── favicon.ico
│   ├── favicon.png
│   ├── nofanart.jpg
│   └── noposter.jpg
├── templates\
│   ├── actor.html
│   ├── actors.html
│   ├── detail.html
│   ├── genre.html
│   ├── genres.html
│   ├── index.html
│   ├── series.html
│   └── serieslist.html
├── .gitattributes
├── .gitignore
├── actors.go
├── api_actors.go
├── api_genres.go
├── api_series.go
├── api_video.go
├── CHANGELOG.md
├── config.go
├── config.yaml
├── db.go
├── gen-structure.ps1
├── genres.go
├── go.mod
├── go.sum
├── identifier.sqlite
├── library.db
├── library.db-shm
├── library.db-wal
├── logger.go
├── main.go
├── README.md
├── run.ps1
├── search.go
├── series.go
├── snapshots.go
├── stats.go
├── subtitles.go
└── video_library_go.exe

android\
├── .kotlin\
│   ├── errors\
│   │   └── errors-1791374873350.log
│   └── sessions\
├── app\
│   ├── src\
│   │   ├── main\
│   │   │   ├── java\
│   │   │   │   └── com\
│   │   │   │       └── example\
│   │   │   │           └── videolibrary\
│   │   │   │               ├── data\
│   │   │   │               │   ├── api\
│   │   │   │               │   │   ├── models\
│   │   │   │               │   │   │   ├── ActorDto.kt
│   │   │   │               │   │   │   ├── ActorInfoDto.kt
│   │   │   │               │   │   │   ├── CategoryDetailDto.kt
│   │   │   │               │   │   │   ├── GenreDto.kt
│   │   │   │               │   │   │   ├── SeriesDto.kt
│   │   │   │               │   │   │   ├── SubtitleDto.kt
│   │   │   │               │   │   │   ├── VideoDto.kt
│   │   │   │               │   │   │   └── VideoListResponse.kt
│   │   │   │               │   │   ├── ApiClient.kt
│   │   │   │               │   │   └── ApiService.kt
│   │   │   │               │   ├── repository\
│   │   │   │               │   │   ├── ActorRepository.kt
│   │   │   │               │   │   ├── CategoryRepository.kt
│   │   │   │               │   │   ├── ConfigRepository.kt
│   │   │   │               │   │   ├── PlayStatsRepository.kt
│   │   │   │               │   │   ├── VideoCache.kt
│   │   │   │               │   │   └── VideoRepository.kt
│   │   │   │               │   └── DataStoreExt.kt
│   │   │   │               ├── ui\
│   │   │   │               │   ├── actor\
│   │   │   │               │   │   ├── ActorListScreen.kt
│   │   │   │               │   │   ├── ActorListViewModel.kt
│   │   │   │               │   │   ├── ActorScreen.kt
│   │   │   │               │   │   └── ActorViewModel.kt
│   │   │   │               │   ├── category\
│   │   │   │               │   │   ├── CategoryScreen.kt
│   │   │   │               │   │   └── CategoryViewModel.kt
│   │   │   │               │   ├── components\
│   │   │   │               │   │   ├── AlphabetIndexBar.kt
│   │   │   │               │   │   ├── InlineNameSearchBar.kt
│   │   │   │               │   │   ├── InlineSearchHost.kt
│   │   │   │               │   │   ├── LoadingIndicator.kt
│   │   │   │               │   │   ├── PosterCard.kt
│   │   │   │               │   │   └── VideoGrid.kt
│   │   │   │               │   ├── detail\
│   │   │   │               │   │   ├── DetailScreen.kt
│   │   │   │               │   │   └── DetailViewModel.kt
│   │   │   │               │   ├── home\
│   │   │   │               │   │   ├── HomeScreen.kt
│   │   │   │               │   │   └── HomeViewModel.kt
│   │   │   │               │   ├── navigation\
│   │   │   │               │   │   └── NavGraph.kt
│   │   │   │               │   ├── player\
│   │   │   │               │   │   ├── PlayerControls.kt
│   │   │   │               │   │   ├── PlayerScreen.kt
│   │   │   │               │   │   ├── PlayerSettings.kt
│   │   │   │               │   │   └── PlayerViewModel.kt
│   │   │   │               │   ├── search\
│   │   │   │               │   │   ├── InlineSearchViewModel.kt
│   │   │   │               │   │   └── SearchScreen.kt
│   │   │   │               │   ├── settings\
│   │   │   │               │   │   └── SettingsScreen.kt
│   │   │   │               │   └── theme\
│   │   │   │               │       ├── Color.kt
│   │   │   │               │       ├── Theme.kt
│   │   │   │               │       └── Type.kt
│   │   │   │               ├── util\
│   │   │   │               │   └── Constants.kt
│   │   │   │               ├── MainActivity.kt
│   │   │   │               └── VideoLibraryApp.kt
│   │   │   ├── res\
│   │   │   │   ├── drawable\
│   │   │   │   │   ├── exo_black_scrim.xml
│   │   │   │   │   ├── ic_back.xml
│   │   │   │   │   ├── ic_ff10.xml
│   │   │   │   │   ├── ic_launcher_foreground.xml
│   │   │   │   │   ├── ic_launcher.xml
│   │   │   │   │   ├── ic_pause.xml
│   │   │   │   │   ├── ic_play.xml
│   │   │   │   │   ├── ic_rew10.xml
│   │   │   │   │   ├── ic_screen_rotation.xml
│   │   │   │   │   └── ic_settings.xml
│   │   │   │   ├── layout\
│   │   │   │   ├── values\
│   │   │   │   │   ├── colors.xml
│   │   │   │   │   ├── strings.xml
│   │   │   │   │   └── themes.xml
│   │   │   │   └── xml\
│   │   │   │       └── network_security_config.xml
│   │   │   └── AndroidManifest.xml
│   │   └── test\
│   │       └── java\
│   │           └── com\
│   │               └── example\
│   │                   └── videolibrary\
│   │                       └── ExampleUnitTest.kt
│   ├── build.gradle.kts
│   └── proguard-rules.pro
├── gradle\
│   └── wrapper\
│       └── gradle-wrapper.properties
├── build.gradle.kts
├── gradle.properties
├── local.properties
└── settings.gradle.kts
```
