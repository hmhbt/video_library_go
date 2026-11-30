package com.example.videolibrary.ui.navigation

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.videolibrary.data.repository.ConfigRepository
import com.example.videolibrary.ui.actor.ActorScreen
import com.example.videolibrary.ui.detail.DetailScreen
import com.example.videolibrary.ui.home.HomeScreen
import com.example.videolibrary.ui.search.SearchScreen
import com.example.videolibrary.ui.settings.SettingsScreen
import com.example.videolibrary.ui.actor.ActorListScreen
import android.net.Uri
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.example.videolibrary.ui.category.CategoryKind
import com.example.videolibrary.ui.category.CategoryScreen

// 路由定义
sealed class Screen(
    val route: String,
) {
    object Home : Screen("home")

    object Detail : Screen("detail/{videoId}") {
        fun createRoute(videoId: String) = "detail/${Uri.encode(videoId)}"
    }

    object Player : Screen("player/{videoId}?playUrl={playUrl}&title={title}&count={count}") {
        // 正片：不带播放地址，由 PlayerViewModel 按 /video/{id} 拼
        fun createRoute(videoId: String) =
            "player/${Uri.encode(videoId)}?playUrl=&title=&count=1"

        // ★ 花絮：直接带后端给的完整 URL；count=0 → 不计播放次数
        fun createExtraRoute(videoId: String, playUrl: String, title: String) =
            "player/${Uri.encode(videoId)}?playUrl=${Uri.encode(playUrl)}" +
                    "&title=${Uri.encode(title)}&count=0"
    }

    object Search : Screen("search")
    object Actors : Screen("actors")
    object Actor : Screen("actor/{actorName}") {
        fun createRoute(actorName: String) = "actor/" + Uri.encode(actorName)
    }
    // ★ 类型总览
    object Genres : Screen("genres")
    // ★ 类型作品墙
    object GenreDetail : Screen("genres/{name}") {
        fun createRoute(name: String) = "genres/" + Uri.encode(name)
    }
    // ★ 系列总览
    object Series : Screen("series")
    // ★ 系列作品墙
    object SeriesDetail : Screen("series/{name}") {
        fun createRoute(name: String) = "series/" + Uri.encode(name)
    }

    object Settings : Screen("settings")
}

@Suppress("FunctionName")
@Composable
fun NavGraph(navController: NavHostController = rememberNavController()) {
    // ★ 安全返回：350ms 时间防抖（> 默认切页动画 ~300ms）+ 根页不再 pop。
    //   根治「连点返回，过渡期旧页面按钮仍可点击」造成的重复 pop、空栈白屏。
    val lastBackMs = remember { longArrayOf(0L) }
    val safePopBack: () -> Unit = {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastBackMs[0] > 350L) {
            lastBackMs[0] = now
            if (navController.previousBackStackEntry != null) {  // 已在 Home 就什么都不做
                navController.popBackStack()
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Screen.Home.route,
    ) {
        composable(Screen.Home.route) {
            HomeScreen(
                onVideoClick = { videoId ->
                    navController.navigate(Screen.Detail.createRoute(videoId))
                },
                onSettingsClick = {
                    navController.navigate(Screen.Settings.route)
                },
                onGenresClick = { navController.navigate(Screen.Genres.route) },
                onSeriesClick = { navController.navigate(Screen.Series.route) },
                onAllActorsClick = { navController.navigate(Screen.Actors.route) },

            )
        }

        composable(Screen.Detail.route) { backStackEntry ->
            val videoId = backStackEntry.arguments?.getString("videoId") ?: ""
            val context = LocalContext.current
            val configRepo = remember { ConfigRepository(context.applicationContext) }
            val serverUrl by configRepo.serverUrl.collectAsState(initial = "")

            DetailScreen(
                videoId = videoId,
                serverUrl = serverUrl,
                onBackClick = safePopBack,
                onPlayClick = { id ->
                    navController.navigate(Screen.Player.createRoute(id))
                },
                onExtraClick = { playUrl, title ->          // ★ 新增
                    navController.navigate(
                        Screen.Player.createExtraRoute(videoId, playUrl, title)
                    )
                },
                onAllActorsClick = { navController.navigate(Screen.Actors.route) },
                onActorClick = { actorName ->
                    navController.navigate(Screen.Actor.createRoute(actorName))
                },
                onGenreClick = { genre ->
                    navController.navigate(Screen.GenreDetail.createRoute(genre))
                },
            )
        }

        composable(
            route = Screen.Player.route,
            arguments =
                listOf(
                    navArgument("playUrl") { type = NavType.StringType; defaultValue = "" },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("count") { type = NavType.StringType; defaultValue = "1" },
                ),
        ) { backStackEntry ->
            val videoId = backStackEntry.arguments?.getString("videoId")
            if (videoId.isNullOrBlank()) {
                LaunchedEffect(Unit) { navController.popBackStack() }
                return@composable
            }

            // ★ 新增：花絮直连地址 / 显示标题 / 是否计数
            val playUrl =
                backStackEntry.arguments?.getString("playUrl")?.takeIf { it.isNotBlank() }
            val displayTitle = backStackEntry.arguments?.getString("title").orEmpty()
            val trackPlay = backStackEntry.arguments?.getString("count") != "0"

            val context = LocalContext.current
            val playerViewModel: com.example.videolibrary.ui.player.PlayerViewModel =
                viewModel(
                    factory =
                        object : ViewModelProvider.Factory {
                            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                                @Suppress("UNCHECKED_CAST")
                                return com.example.videolibrary.ui.player.PlayerViewModel(
                                    context.applicationContext as Application,
                                ) as T
                            }
                        },
                )

            com.example.videolibrary.ui.player.PlayerScreen(
                videoId = videoId,
                viewModel = playerViewModel,
                onBack = safePopBack,
                playUrl = playUrl,
                displayTitle = displayTitle,
                trackPlay = trackPlay,
            )
        }

        composable(Screen.Search.route) {
            SearchScreen(
                onBackClick = safePopBack,
                onVideoClick = { videoId ->
                    navController.navigate(Screen.Detail.createRoute(videoId))
                },
            )
        }

        composable(Screen.Actors.route) {
            val context = LocalContext.current
            val configRepo = remember { ConfigRepository(context.applicationContext) }
            val serverUrl by configRepo.serverUrl.collectAsState(initial = "")
            ActorListScreen(
                serverUrl = serverUrl,
                onBackClick = safePopBack,
                onActorClick = { actorName ->
                    navController.navigate(Screen.Actor.createRoute(actorName))
                },
            )
        }

        composable(Screen.Actor.route) { backStackEntry ->
            val actorName = backStackEntry.arguments?.getString("actorName") ?: ""
            val context = LocalContext.current
            val configRepo = remember { ConfigRepository(context.applicationContext) }
            val serverUrl by configRepo.serverUrl.collectAsState(initial = "")

            ActorScreen(
                actorName = actorName,
                serverUrl = serverUrl,
                onBackClick = safePopBack,
                onVideoClick = { videoId ->
                    navController.navigate(Screen.Detail.createRoute(videoId))
                },
            )
        }

        // ★ 新增：类型总览
        composable(Screen.Genres.route) {
            val context = LocalContext.current
            val configRepo = remember { ConfigRepository(context.applicationContext) }
            val serverUrl by configRepo.serverUrl.collectAsState(initial = "")
            CategoryScreen(
                kind = CategoryKind.GENRE,
                serverUrl = serverUrl,
                onBackClick = safePopBack,
                onItemClick = { name -> navController.navigate(Screen.GenreDetail.createRoute(name)) },
                onVideoClick = { id -> navController.navigate(Screen.Detail.createRoute(id)) },
            )
        }

        // ★ 新增：类型作品墙
        composable(Screen.GenreDetail.route) { backStackEntry ->
            val name = backStackEntry.arguments?.getString("name") ?: ""
            val context = LocalContext.current
            val configRepo = remember { ConfigRepository(context.applicationContext) }
            val serverUrl by configRepo.serverUrl.collectAsState(initial = "")
            CategoryScreen(
                kind = CategoryKind.GENRE,
                name = name,
                serverUrl = serverUrl,
                onBackClick = safePopBack,
                onItemClick = {},
                onVideoClick = { id -> navController.navigate(Screen.Detail.createRoute(id)) },
            )
        }

        // ★ 新增：系列总览
        composable(Screen.Series.route) {
            val context = LocalContext.current
            val configRepo = remember { ConfigRepository(context.applicationContext) }
            val serverUrl by configRepo.serverUrl.collectAsState(initial = "")
            CategoryScreen(
                kind = CategoryKind.SERIES,
                serverUrl = serverUrl,
                onBackClick = safePopBack,
                onItemClick = { name -> navController.navigate(Screen.SeriesDetail.createRoute(name)) },
                onVideoClick = { id -> navController.navigate(Screen.Detail.createRoute(id)) },
            )
        }

        // ★ 新增：系列作品墙
        composable(Screen.SeriesDetail.route) { backStackEntry ->
            val name = backStackEntry.arguments?.getString("name") ?: ""
            val context = LocalContext.current
            val configRepo = remember { ConfigRepository(context.applicationContext) }
            val serverUrl by configRepo.serverUrl.collectAsState(initial = "")
            CategoryScreen(
                kind = CategoryKind.SERIES,
                name = name,
                serverUrl = serverUrl,
                onBackClick = safePopBack,
                onItemClick = {},
                onVideoClick = { id -> navController.navigate(Screen.Detail.createRoute(id)) },
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                onBackClick = safePopBack,
            )
        }
    }
}