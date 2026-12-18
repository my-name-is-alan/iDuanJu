package app.ziyuanbao

import android.app.Application
import app.ziyuanbao.core.hongguo.HGPlayerDevice
import app.ziyuanbao.core.hongguo.HongguoClient
import app.ziyuanbao.data.LibraryStore
import app.ziyuanbao.data.SettingsStore

class IdjApp : Application(), coil.ImageLoaderFactory {
    lateinit var settings: SettingsStore
        private set
    /** 用户可配置的内容过滤词表（我的 → 内容过滤词表）；启动时把保存的词推入 core 过滤器。 */
    lateinit var contentFilter: app.ziyuanbao.data.ContentFilterStore
        private set
    lateinit var hongguo: HongguoClient
        private set
    lateinit var hgWebAccount: app.ziyuanbao.data.HongguoWebAccount
        private set
    lateinit var library: LibraryStore
        private set
    lateinit var plugins: app.ziyuanbao.plugin.PluginStore
        private set
    lateinit var pluginAccounts: app.ziyuanbao.plugin.PluginAccountManager
        private set
    lateinit var tdlib: app.ziyuanbao.tg.TDLibService
        private set
    lateinit var tg: app.ziyuanbao.tg.TGStore
        private set
    lateinit var manga: app.ziyuanbao.manga.MangaStore
        private set
    lateinit var huangguo: app.ziyuanbao.core.huangguo.HuangguoClient
        private set
    lateinit var updater: app.ziyuanbao.update.AppUpdater
        private set
    lateinit var webdav: app.ziyuanbao.data.WebDAVSync
        private set
    lateinit var musicStore: app.ziyuanbao.music.MusicStore
        private set
    lateinit var lxMusicStore: app.ziyuanbao.music.LXMusicSourceStore
        private set
    lateinit var musicFreeStore: app.ziyuanbao.music.MusicFreePluginStore
        private set
    lateinit var musicPlayer: app.ziyuanbao.music.MusicPlayerController
        private set
    val toolStore by lazy { app.ziyuanbao.tool.ToolStore(this) }
    val toolFiles by lazy { app.ziyuanbao.tool.ToolFileBridge(this) }
    val toolStreams by lazy { app.ziyuanbao.tool.ToolStreamBridge() }
    val rssStore by lazy { app.ziyuanbao.rss.RssStore(this) }
    val rssRepository by lazy {
        app.ziyuanbao.rss.RssRepository(
            app.ziyuanbao.rss.RssStoreStorage(rssStore),
            pluginLoader = { plugins.rss(it) },
        )
    }

    /** Covers: 黄果 CDNs obfuscate images (AES / XOR) — decoded in an OkHttp interceptor. */
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .okHttpClient {
            okhttp3.OkHttpClient.Builder().addInterceptor(app.ziyuanbao.huangguo.CoverDecryptInterceptor).build()
        }
        .diskCache {
            coil.disk.DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(128L * 1024 * 1024)
                .build()
        }
        .components {
            add(app.ziyuanbao.plugin.PluginImageFetcher.Factory())
            add(app.ziyuanbao.tg.TDLibImageFetcher.Factory())
        }
        .crossfade(false).build()

    override fun onCreate() {
        super.onCreate()
        instance = this
        app.ziyuanbao.ui.components.GlassRenderSafety.init(this)
        app.ziyuanbao.ui.components.StartupCrashLog.install(this)
        settings = SettingsStore(this)
        contentFilter = app.ziyuanbao.data.ContentFilterStore(this).also { it.apply() }
        app.ziyuanbao.core.plugin.PluginHost.toolCapabilityBridge = app.ziyuanbao.tool.ToolHostBridge::handle
        app.ziyuanbao.core.novel.NovelSources.configureStorage(filesDir)
        HGPlayerDevice.storageDir = filesDir
        app.ziyuanbao.core.hongguo.HGNet.playerUsesSystemProxy = settings.playerUsesSystemProxy
        HGPlayerDevice.overrideProvider = {
            settings.playerDeviceOverride()?.let { it }
        }
        hongguo = HongguoClient(filesDir)
        hgWebAccount = app.ziyuanbao.data.HongguoWebAccount(this)
        app.ziyuanbao.core.hls.HLSAdFilter.enabled = getSharedPreferences("idj", MODE_PRIVATE).getBoolean("stv.hls.adstrip", true)
        library = LibraryStore(this)
        plugins = app.ziyuanbao.plugin.PluginStore(this)
        pluginAccounts = app.ziyuanbao.plugin.PluginAccountManager(this)
        tdlib = app.ziyuanbao.tg.TDLibService(this)
        tdlib.bootstrapAsync()
        tg = app.ziyuanbao.tg.TGStore(this)
        manga = app.ziyuanbao.manga.MangaStore(this)
        huangguo = app.ziyuanbao.core.huangguo.HuangguoClient(filesDir, app.ziyuanbao.huangguo.PrefsMap(this), app.ziyuanbao.huangguo.WebViewCookieJar)
        app.ziyuanbao.core.hls.HLSAdFilter.enabled = settings.adStripEnabled
        updater = app.ziyuanbao.update.AppUpdater(this)
        webdav = app.ziyuanbao.data.WebDAVSync(this)
        app.ziyuanbao.music.AppAudioArbiter.init(this)
        musicStore = app.ziyuanbao.music.MusicStore(this)
        lxMusicStore = app.ziyuanbao.music.LXMusicSourceStore(this)
        musicFreeStore = app.ziyuanbao.music.MusicFreePluginStore(this)
        musicPlayer = app.ziyuanbao.music.MusicPlayerController(this, musicStore)
        val rssPrefs = getSharedPreferences("rss", MODE_PRIVATE)
        app.ziyuanbao.rss.RssSyncWorker.schedule(this, rssPrefs.getBoolean("background", false))
        // idj1 novel plugins: core engine asks the app for a plugin instance; the reader's progress writes push
        // to the site's official bookshelf through the shared PluginAccountManager (SPEC_ZH §6.6).
        app.ziyuanbao.core.plugin.PluginNovelBridge.resolver = { id ->
            runCatching { plugins.novel(id) }.getOrNull()
        }
        app.ziyuanbao.core.novel.NovelSources.onChapterLoaded = { sourceId, bookId, chapterIndex, chapterId ->
            app.ziyuanbao.core.plugin.PluginNovelSource.pluginIdOf(sourceId)?.let { pid ->
                pluginAccounts.notePluginChapter(pid, bookId, chapterIndex, chapterId)
            }
        }
        app.ziyuanbao.core.novel.NovelSources.onProgress = { sourceId, bookId, chapterIndex, _ ->
            app.ziyuanbao.core.plugin.PluginNovelSource.pluginIdOf(sourceId)?.let { pid ->
                pluginAccounts.reportNovelProgressAsync(pid, bookId, chapterIndex)
            }
        }
        app.ziyuanbao.core.novel.LegadoWebView.backstage = app.ziyuanbao.novel.AndroidBackstageWebView(this)
        app.ziyuanbao.core.novel.LegadoCookies.bridge = object : app.ziyuanbao.core.novel.LegadoCookies.PlatformBridge {
            override fun getCookies(url: String): String? = runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull()
            override fun setCookie(url: String, cookieHeader: String) {
                runCatching {
                    val cm = android.webkit.CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setCookie(url, cookieHeader)
                    cm.flush()
                }
            }
            override fun removeCookiesForDomain(url: String) {
                runCatching {
                    val cm = android.webkit.CookieManager.getInstance()
                    val existing = cm.getCookie(url) ?: return
                    for (part in existing.split(';')) {
                        val name = part.substringBefore('=').trim()
                        if (name.isNotEmpty()) cm.setCookie(url, "$name=; Max-Age=0; Path=/")
                    }
                    cm.flush()
                }
            }
        }
    }

    companion object {
        lateinit var instance: IdjApp
            private set
    }
}
