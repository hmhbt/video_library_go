package com.example.videolibrary.ui.player

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.example.videolibrary.data.api.models.SubtitleDto
import com.example.videolibrary.data.repository.ConfigRepository
import com.example.videolibrary.data.repository.PlayStatsRepository
import com.example.videolibrary.data.repository.VideoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.core.net.toUri

/** 设置面板里的一行字幕选项；index 对应 MediaItem 里的 SubtitleConfiguration 顺序 */
data class SubtitleOption(
    val index: Int,
    val label: String,
    val language: String,
)

class PlayerViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val playRepo = PlayStatsRepository(appContext)
    private val configRepo = ConfigRepository(appContext)
    private val videoRepo = VideoRepository(appContext)   // ★ 字幕详情，优先命中 VideoCache

    @OptIn(UnstableApi::class)
    private fun createPlayer(): ExoPlayer {
        // ★ 默认 LoadControl 在 seek(rebuffer) 后要攒够 5000ms 才恢复播放，
        //   模拟机走 10.0.2.2 端口转发时正好卡 1-2s。恢复门槛压到 1s。
        val loadControl =
            DefaultLoadControl
                .Builder()
                .setBufferDurationsMs(
                    50_000,  // minBufferMs 预缓冲蓄水，防连续 seek 断供
                    50_000,  // maxBufferMs
                    2_500,   // bufferForPlaybackMs
                    2_000,   // seek 后 5000 → 2000，仍快 2.5 倍
                )
                .build()
        return ExoPlayer
            .Builder(appContext)
            .setLoadControl(loadControl)
            .setSeekForwardIncrementMs(10_000L)
            .setSeekBackIncrementMs(10_000L)
            .build()
            .apply { playWhenReady = true }
    }

    val exoPlayer: ExoPlayer by lazy { createPlayer() }

    private var loadedUrl: String? = null

    // ★ load / retry 共用同一个含字幕的 MediaItem，错误重试后字幕不丢
    private var preparedItem: MediaItem? = null

    private val mutableVideoUrl = MutableStateFlow<String?>(null)
    val videoUrl: StateFlow<String?> = mutableVideoUrl.asStateFlow()

    private val _subtitleOptions = MutableStateFlow<List<SubtitleOption>>(emptyList())
    val subtitleOptions: StateFlow<List<SubtitleOption>> = _subtitleOptions.asStateFlow()

    private val _selectedSubtitle = MutableStateFlow<Int?>(null)   // null = 关闭
    val selectedSubtitle: StateFlow<Int?> = _selectedSubtitle.asStateFlow()

    @OptIn(UnstableApi::class)
    private fun buildMediaItem(
        url: String,
        tracks: List<SubtitleDto>,
        base: String,
        defaultIdx: Int,
    ): MediaItem {
        val b = MediaItem.Builder().setUri(url)
        val configs =
            tracks.mapIndexed { i, tr ->
                val cb =
                    MediaItem.SubtitleConfiguration
                        .Builder((base + tr.url).toUri())
                        .setMimeType(MimeTypes.TEXT_VTT)
                        .setLabel(tr.label)
                        // ★ 没有任何 default 时，给第一条补上，保证「打开就有字幕」
                        .setSelectionFlags(
                            if (tr.default || i == defaultIdx) C.SELECTION_FLAG_DEFAULT else 0
                        )
                if (tr.language.isNotBlank()) cb.setLanguage(tr.language)
                cb.build()
            }
        b.setSubtitleConfigurations(configs)
        return b.build()
    }

    // ★ 切新片前清掉上一次「关闭字幕 / 手动选轨」的 player 级设置，避免串到下一部
    @OptIn(UnstableApi::class)
    private fun resetTextTrackSelection() {
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .build()
    }

    fun getVideoUrl(videoId: String, directUrl: String? = null) {
        viewModelScope.launch {
            // ★ 花絮：直连地址透传，不挂字幕（和网页端 isMain 隔离同口径）
            if (!directUrl.isNullOrBlank()) {
                preparedItem = MediaItem.fromUri(directUrl)
                _subtitleOptions.value = emptyList()
                _selectedSubtitle.value = null
                mutableVideoUrl.value = directUrl
                return@launch
            }

            val serverUrl = try {
                configRepo.serverUrl.first()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("PlayerVM", "读取 serverUrl 失败，回退默认地址", e)
                ""
            }
            val base =
                (serverUrl.ifBlank {
                    getApplication<Application>()
                        .getSharedPreferences("app_config", 0)
                        .getString("server_url", "") ?: ""
                }).trimEnd('/')
            // 番号含中文/空格，必须编码；后端 handleVideo 用 url.PathUnescape 解码
            val url = "$base/video/${Uri.encode(videoId)}"

            // 缓存优先，拿不到也不影响播放
            val subs = try {
                videoRepo.getVideoDetail(videoId).subtitles
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("PlayerVM", "获取字幕失败，本次不挂字幕", e)
                emptyList()
            }
            val usable = subs.filter { it.format != "ass" && it.format != "ssa" }
            val defaultIdx = usable.indexOfFirst { it.default }.takeIf { it >= 0 } ?: 0

            _subtitleOptions.value =
                usable.mapIndexed { i, tr ->
                    SubtitleOption(i, tr.label.ifBlank { "轨 ${i + 1}" }, tr.language)
                }
            _selectedSubtitle.value = if (usable.isEmpty()) null else defaultIdx

            // 必须先备好 item 再发 videoUrl，保证 LaunchedEffect 触发时已就位
            preparedItem = buildMediaItem(url, usable, base, defaultIdx)
            mutableVideoUrl.value = url
        }
    }

    fun load(url: String) {
        if (url == loadedUrl && exoPlayer.currentMediaItem != null) return
        loadedUrl = url
        resetTextTrackSelection()
        // ★ 不调 stop()：它会把 playWhenReady 清成 false 并丢弃进度
        exoPlayer.setMediaItem(preparedItem ?: MediaItem.fromUri(url))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    /** 错误态重试：绕过 load() 幂等判断，且复用同一个含字幕的 MediaItem */
    fun retry(url: String) {
        exoPlayer.setMediaItem(preparedItem ?: MediaItem.fromUri(url))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        loadedUrl = url
    }

    /** 设置面板选择：null = 关闭字幕；否则用 TrackSelectionOverride 精确指定第 N 条 */
    @OptIn(UnstableApi::class)
    fun selectSubtitle(index: Int?) {
        _selectedSubtitle.value = index
        val b =
            exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (index == null) {
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            var n = 0
            var applied = false
            for (g in exoPlayer.currentTracks.groups) {
                if (g.type != C.TRACK_TYPE_TEXT) continue
                for (i in 0 until g.length) {
                    if (n == index) {
                        b.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                        applied = true
                        break
                    }
                    n++
                }
                if (applied) break
            }
            if (!applied) {   // 轨道信息还没就绪时的兜底
                val lang = _subtitleOptions.value.getOrNull(index)?.language.orEmpty()
                if (lang.isNotBlank()) b.setPreferredTextLanguage(lang)
            }
        }
        exoPlayer.trackSelectionParameters = b.build()
    }

    fun reportPlay(videoId: String) {
        viewModelScope.launch {
            try {
                playRepo.reportPlay(videoId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("PlayerVM", "上报播放次数失败", e)
            }
        }
    }

    override fun onCleared() {
        exoPlayer.release()
    }
}