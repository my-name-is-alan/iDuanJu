package app.iduanju.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.iduanju.core.home.ModuleFolder
import app.iduanju.core.home.ModuleSystem
import app.iduanju.core.home.NavModule
import app.iduanju.core.theme.AppAppearanceMode

data class HomeFolder(
    val id: String,
    val name: String,
    val icon: String = "folder",
    val sourceKeys: List<String> = emptyList(),
    val lastActiveKey: String? = null,
    val locked: Boolean = false,
)

/** Public hygiene: optional player device override "did,iid" — never hard-coded. */
class SettingsStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("idj", Context.MODE_PRIVATE)

    var showChannelsTab by mutableStateOf(sp.getBoolean("stv.home.showChannels", true))
        private set
    // U30：底部导航模块统一状态（首页/找剧/音乐/小说/漫画/我的）；旧 show*Tab 改为派生，
    // 备份导出/恢复与指纹继续读写同一语义，调用方不用改。
    var navHiddenModules by mutableStateOf<Set<String>>(readStringList(KEY_NAV_HIDDEN).toSet())
        private set
    var navModuleFolders by mutableStateOf<List<ModuleFolder>>(readNavFolders())
        private set
    /** 漫画是否在底部导航显示（派生自导航模块隐藏集）。 */
    val showMangaTab: Boolean get() = NavModule.MANGA.key !in navHiddenModules
    /** 小说是否在底部导航显示（派生自导航模块隐藏集）。 */
    val showNovelTab: Boolean get() = NavModule.NOVEL.key !in navHiddenModules
    /** 音乐是否在底部导航显示（派生自导航模块隐藏集）。 */
    val showMusicTab: Boolean get() = NavModule.MUSIC.key !in navHiddenModules
    private val adultState = mutableStateOf(sp.getBoolean("gate.adult", false))
    /** Compose state so home / search / 频道 / 漫画 re-filter as soon as the gate changes in 我的. */
    var adultUnlocked: Boolean
        get() = adultState.value
        set(v) { adultState.value = v; sp.edit().putBoolean("gate.adult", v).apply() }
    // U14 成人开关拆分（对标 iOS SourceGate：adultChannels / adultManga / huangguo，
    // 键名与 iOS 相同以便跨平台配置同步）。缺键时默认取旧总开关的值（旧数据迁移：
    // 旧总开关开 = 三个分开关都开，关 = 都关），见 init 里的迁移。
    private val adultChannelsState = mutableStateOf(sp.getBoolean(KEY_ADULT_CHANNELS, adultState.value))
    var adultChannels: Boolean
        get() = adultChannelsState.value
        set(v) { adultChannelsState.value = v; sp.edit().putBoolean(KEY_ADULT_CHANNELS, v).apply() }
    private val adultMangaState = mutableStateOf(sp.getBoolean(KEY_ADULT_MANGA, adultState.value))
    var adultManga: Boolean
        get() = adultMangaState.value
        set(v) { adultMangaState.value = v; sp.edit().putBoolean(KEY_ADULT_MANGA, v).apply() }
    private val adultHuangguoState = mutableStateOf(sp.getBoolean(KEY_ADULT_HUANGGUO, adultState.value))
    var adultHuangguo: Boolean
        get() = adultHuangguoState.value
        set(v) { adultHuangguoState.value = v; sp.edit().putBoolean(KEY_ADULT_HUANGGUO, v).apply() }
    /** 成人 Telegram 频道是否显示：总开关 AND 频道分开关 AND 本次已验证（iOS `showAdultChannels`）。 */
    val showAdultChannels: Boolean get() = adultUnlocked && adultChannels && sourceLockUnlocked
    /** 成人漫画源是否显示：总开关 AND 漫画分开关 AND 本次已验证（iOS `showAdultManga`）。 */
    val showAdultManga: Boolean get() = adultUnlocked && adultManga && sourceLockUnlocked
    /** 黄果是否显示：总开关 AND 黄果分开关 AND 本次已验证（iOS `showHuangguo`）。 */
    val showHuangguo: Boolean get() = adultUnlocked && adultHuangguo && sourceLockUnlocked

    // U15 隐藏片源锁（源级锁，对标 iOS SourceGate `lockEnabled` / `unlocked`，
    // 键名与 iOS 相同：`stv.sources.lock`）。`unlocked` 只存内存：
    // 冷启动时锁开着就是未验证（`!lockEnabled`），切后台重锁，关锁即视为已验证。
    private val lockEnabledState = mutableStateOf(sp.getBoolean(KEY_SOURCE_LOCK, false))
    /** 隐藏片源锁是否开启（持久化）。 */
    var lockEnabled: Boolean
        get() = lockEnabledState.value
        private set(v) { lockEnabledState.value = v; sp.edit().putBoolean(KEY_SOURCE_LOCK, v).apply() }
    private val sourceLockUnlockedState =
        mutableStateOf(!sp.getBoolean(KEY_SOURCE_LOCK, false))
    /** 本次启动是否已验证通过（仅内存；锁关时恒为 true）。 */
    var sourceLockUnlocked: Boolean
        get() = sourceLockUnlockedState.value
        private set(v) { sourceLockUnlockedState.value = v }
    /** 成人插件源是否可见：总开关 AND 本次已验证（iOS 动态源 `!isAdult || unlocked` 的等价写法）。 */
    val adultVisible: Boolean get() = adultUnlocked && sourceLockUnlocked
    /** 关锁是否需要先验证：锁开着且本次还没验证过（iOS `setLock(false)` 的分支）。 */
    val needsAuthToTurnOffSourceLock: Boolean get() = lockEnabled && !sourceLockUnlocked

    /**
     * 开关隐藏片源锁（对标 iOS `setLock(_:)`；调用方已先完成设备验证）。
     * 开锁 → 同时视为本次已验证；关锁 → 锁关了就不再拦。
     */
    fun setSourceLock(on: Boolean) {
        val next = app.iduanju.core.adult.SourceLockState(lockEnabled, sourceLockUnlocked).setLock(on)
        lockEnabled = next.lockEnabled
        sourceLockUnlocked = next.unlocked
    }

    /** 验证通过，本次启动显示 18+ 片源（对标 iOS `unlock()` 成功时）。 */
    fun unlockSources() {
        sourceLockUnlocked = true
    }

    // U18 外观三档（对标 iOS AppAppearanceMode；键名与 iOS `AppThemeStore.appearanceKey` 相同）。
    // 非法存值回落跟随系统（见 AppAppearanceMode.fromRaw），默认跟随系统 = 旧行为。
    private val appearanceState = mutableStateOf(AppAppearanceMode.fromRaw(sp.getString(AppAppearanceMode.KEY, null)))
    /** 外观：跟随系统 / 浅色 / 深色（持久化）。 */
    var appearance: AppAppearanceMode
        get() = appearanceState.value
        set(v) { appearanceState.value = v; sp.edit().putString(AppAppearanceMode.KEY, v.raw).apply() }
    /** 当前是否深色：跟随系统时取系统值。 */
    fun isDarkTheme(systemDark: Boolean): Boolean = appearance.isDark(systemDark)

    /** 重锁（对标 iOS `relock()`，切后台时调用）：锁开着就回到未验证。 */
    fun relockSources() {
        if (lockEnabled) sourceLockUnlocked = false
    }

    init {
        // U14 旧数据迁移：三个分开关的键都不存在时，说明是旧版本升上来的，
        // 用旧总开关的值初始化三个分开关并落盘；已有分开关键的一概不动。
        if (!sp.contains(KEY_ADULT_CHANNELS) && !sp.contains(KEY_ADULT_MANGA) && !sp.contains(KEY_ADULT_HUANGGUO)) {
            val master = adultState.value
            sp.edit()
                .putBoolean(KEY_ADULT_CHANNELS, master)
                .putBoolean(KEY_ADULT_MANGA, master)
                .putBoolean(KEY_ADULT_HUANGGUO, master)
                .apply()
        }
        // U30 底部导航模块迁移：新隐藏集键不存在时，按旧 show*Tab 种子（频道已删，不迁移）；
        // 文件夹读不到时 readNavFolders 已回落默认分组（影视/其他）。
        if (!sp.contains(KEY_NAV_HIDDEN)) {
            val hidden = buildSet {
                if (!sp.getBoolean("stv.home.showMusic", true)) add(NavModule.MUSIC.key)
                if (!sp.getBoolean("stv.home.showNovel", true)) add(NavModule.NOVEL.key)
                if (!sp.getBoolean("stv.home.showManga", true)) add(NavModule.MANGA.key)
            }
            if (hidden.isNotEmpty()) {
                navHiddenModules = hidden
                writeStringList(KEY_NAV_HIDDEN, hidden.sorted())
            }
        }
    }

    /** 备份恢复时一次性设置总开关与三分开关（U25 映射后调用）。 */
    fun setAdultGate(state: app.iduanju.core.adult.AdultGateState) {
        adultUnlocked = state.master
        adultChannels = state.channels
        adultManga = state.manga
        adultHuangguo = state.huangguo
    }
    var liveFavoriteChannels by mutableStateOf<Set<String>>(readStringList(KEY_LIVE_FAVORITES).toSet())
        private set
    var homeOrder by mutableStateOf<List<String>>(readStringList(KEY_HOME_ORDER))
        private set
    var homeHidden by mutableStateOf<Set<String>>(readStringList(KEY_HOME_HIDDEN).toSet() - "hongguo")
        private set
    var homeFolders by mutableStateOf<List<HomeFolder>>(readFolders())
        private set
    var homeAliases by mutableStateOf<Map<String, String>>(readStringMap(KEY_HOME_ALIASES))
        private set
    var pinnedSearchSources by mutableStateOf<List<String>>(readStringList(KEY_PINNED_SEARCH))
        private set
    var unlockedFolderIds by mutableStateOf<Set<String>>(emptySet())
        private set

    fun updateShowChannelsTab(on: Boolean) { showChannelsTab = on; sp.edit().putBoolean("stv.home.showChannels", on).apply() }
    fun updateShowMangaTab(on: Boolean) { setNavModuleHidden(NavModule.MANGA.key, !on) }
    fun updateShowNovelTab(on: Boolean) { setNavModuleHidden(NavModule.NOVEL.key, !on) }
    fun updateShowMusicTab(on: Boolean) { setNavModuleHidden(NavModule.MUSIC.key, !on) }

    /** U30：设置导航模块隐藏（首页/我的固定显示，调用会被忽略；未知 key 忽略）。 */
    fun setNavModuleHidden(key: String, hidden: Boolean) {
        val module = NavModule.byKey(key) ?: return
        if (module.fixed) return
        val next = if (hidden) navHiddenModules + key else navHiddenModules - key
        if (next == navHiddenModules) return
        navHiddenModules = next
        writeStringList(KEY_NAV_HIDDEN, next.sorted())
    }

    /** U30：更新模块文件夹（归一化后落盘）。 */
    fun updateNavFolders(folders: List<ModuleFolder>) {
        val norm = ModuleSystem.normalize(folders)
        if (norm == navModuleFolders) return
        navModuleFolders = norm
        writeNavFolders(norm)
    }

    /** U30：底部导航顺序（首页首位、我的末位，中间按文件夹顺序、跳过隐藏项）。 */
    fun visibleNavModules(): List<String> = ModuleSystem.visibleOrder(navModuleFolders, navHiddenModules)
    fun isLiveFavorite(name: String): Boolean = name.isNotEmpty() && name in liveFavoriteChannels
    fun toggleLiveFavorite(name: String) {
        if (name.isEmpty()) return
        val next = if (name in liveFavoriteChannels) liveFavoriteChannels - name else liveFavoriteChannels + name
        liveFavoriteChannels = next
        writeStringList(KEY_LIVE_FAVORITES, next.sorted())
    }

    fun isHiddenOnHome(key: String): Boolean = key != "hongguo" && key in homeHidden

    fun setHomeHidden(key: String, hidden: Boolean) {
        if (key == "hongguo") return
        val next = if (hidden) homeHidden + key else homeHidden - key
        if (next == homeHidden) return
        homeHidden = next
        writeStringList(KEY_HOME_HIDDEN, next.sorted())
    }

    fun setHomeHiddenBatch(keys: Collection<String>, hidden: Boolean) {
        val valid = keys.filter { it != "hongguo" }
        if (valid.isEmpty()) return
        val next = if (hidden) homeHidden + valid else homeHidden - valid.toSet()
        if (next == homeHidden) return
        homeHidden = next
        writeStringList(KEY_HOME_HIDDEN, next.sorted())
    }

    fun clearHomeHidden() {
        if (homeHidden.isEmpty()) return
        homeHidden = emptySet()
        sp.edit().remove(KEY_HOME_HIDDEN).apply()
    }

    fun orderedKeys(activeKeys: List<String>): List<String> {
        val order = homeOrder
        if (order.isEmpty()) return activeKeys
        val rank = HashMap<String, Int>(order.size)
        order.forEachIndexed { idx, k -> rank.putIfAbsent(k, idx) }
        val known = activeKeys.filter { it in rank }.sortedBy { rank[it]!! }
        val fresh = activeKeys.filter { it !in rank }
        return known + fresh
    }

    fun updateHomeOrder(orderedVisibleKeys: List<String>) {
        val visibleSet = orderedVisibleKeys.toHashSet()
        val hiddenSaved = homeOrder.filter { it !in visibleSet }
        val merged = orderedVisibleKeys + hiddenSaved
        if (merged == homeOrder) return
        homeOrder = merged
        writeStringList(KEY_HOME_ORDER, merged)
    }

    fun resetHomeOrder() {
        if (homeOrder.isEmpty()) return
        homeOrder = emptyList()
        sp.edit().remove(KEY_HOME_ORDER).apply()
    }

    private fun readStringList(key: String): List<String> = runCatching {
        val arr = org.json.JSONArray(sp.getString(key, "[]") ?: "[]")
        buildList { for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(::add) }
    }.getOrDefault(emptyList())

    private fun writeStringList(key: String, values: List<String>) {
        sp.edit().putString(key, org.json.JSONArray(values).toString()).apply()
    }

    fun reloadFromPrefs() {
        showChannelsTab = sp.getBoolean("stv.home.showChannels", true)
        // U30：小说/音乐/漫画 Tab 开关已并入导航模块统一状态（派生自 navHiddenModules）。
        navHiddenModules = readStringList(KEY_NAV_HIDDEN).toSet()
        navModuleFolders = readNavFolders()
        adultState.value = sp.getBoolean("gate.adult", false)
        adultChannelsState.value = sp.getBoolean(KEY_ADULT_CHANNELS, adultState.value)
        adultMangaState.value = sp.getBoolean(KEY_ADULT_MANGA, adultState.value)
        adultHuangguoState.value = sp.getBoolean(KEY_ADULT_HUANGGUO, adultState.value)
        // U15：锁开关随重读恢复；`sourceLockUnlocked` 是本次启动的验证状态，不随重读改变。
        lockEnabledState.value = sp.getBoolean(KEY_SOURCE_LOCK, false)
        // U18：外观三档随重读恢复。
        appearanceState.value = AppAppearanceMode.fromRaw(sp.getString(AppAppearanceMode.KEY, null))
        liveFavoriteChannels = readStringList(KEY_LIVE_FAVORITES).toSet()
        homeOrder = readStringList(KEY_HOME_ORDER)
        homeHidden = readStringList(KEY_HOME_HIDDEN).toSet() - "hongguo"
        homeFolders = readFolders()
        homeAliases = readStringMap(KEY_HOME_ALIASES)
        pinnedSearchSources = readStringList(KEY_PINNED_SEARCH)
    }

    fun displayLabel(key: String, fallback: String): String =
        homeAliases[key]?.takeIf { it.isNotBlank() } ?: fallback

    fun setSourceAlias(key: String, alias: String?) {
        val clean = alias?.trim().orEmpty().take(24)
        val next = LinkedHashMap(homeAliases)
        if (clean.isEmpty()) next.remove(key) else next[key] = clean
        homeAliases = next
        writeStringMap(KEY_HOME_ALIASES, next)
    }

    fun setHomeAliasesBulk(incoming: Map<String, String>) {
        if (incoming.isEmpty()) return
        val next = LinkedHashMap(homeAliases)
        incoming.forEach { (k, v) ->
            val nk = normalizeHomeKey(k)
            val cv = v.trim().take(24)
            if (nk.isNotEmpty() && cv.isNotEmpty()) next[nk] = cv
        }
        homeAliases = next
        writeStringMap(KEY_HOME_ALIASES, next)
    }

    fun createFolder(name: String, icon: String = "folder", sourceKeys: List<String>, locked: Boolean = false, insertNearKey: String? = null): HomeFolder {
        val cleanName = name.trim().take(20).ifEmpty { "新建文件夹" }
        val normKeys = sourceKeys.map(::normalizeHomeKey).filter { it.isNotBlank() }.distinct()
        val fid = "f_" + java.util.UUID.randomUUID().toString().replace("-", "").take(8)
        val cleanedExisting = homeFolders.map { f ->
            f.copy(sourceKeys = f.sourceKeys.filterNot { it in normKeys })
        }.filter { it.sourceKeys.isNotEmpty() }
        val folder = HomeFolder(id = fid, name = cleanName, icon = icon, sourceKeys = normKeys, lastActiveKey = normKeys.firstOrNull(), locked = locked)
        val nextFolders = cleanedExisting + folder
        homeFolders = nextFolders
        if (locked) unlockedFolderIds = unlockedFolderIds - fid
        writeFolders(nextFolders)
        setHomeHiddenBatch(normKeys, false)

        val token = "folder:$fid"
        val curOrder = homeOrder.toMutableList()
        val idx = insertNearKey?.let { curOrder.indexOf(it) } ?: -1
        if (idx >= 0) curOrder.add(idx, token) else curOrder.add(0, token)
        homeOrder = curOrder
        writeStringList(KEY_HOME_ORDER, curOrder)
        return folder
    }

    fun updateFolder(updated: HomeFolder) {
        val normKeys = updated.sourceKeys.map(::normalizeHomeKey).filter { it.isNotBlank() }.distinct()
        if (normKeys.isEmpty()) {
            dissolveFolder(updated.id, foldMembers = false)
            return
        }
        val cleanName = updated.name.trim().take(20).ifEmpty { "文件夹" }
        val resolvedLast = updated.lastActiveKey?.let(::normalizeHomeKey)?.takeIf { it in normKeys } ?: normKeys.first()
        val next = homeFolders.mapNotNull { f ->
            if (f.id == updated.id) {
                updated.copy(name = cleanName, sourceKeys = normKeys, lastActiveKey = resolvedLast)
            } else {
                val rem = f.sourceKeys.filterNot { it in normKeys }
                if (rem.isEmpty()) null else f.copy(sourceKeys = rem, lastActiveKey = f.lastActiveKey?.takeIf { it in rem } ?: rem.first())
            }
        }
        homeFolders = next
        if (updated.locked) unlockedFolderIds = unlockedFolderIds - updated.id
        writeFolders(next)
        setHomeHiddenBatch(normKeys, false)
    }

    fun replaceFoldersFromSync(folders: List<HomeFolder>) {
        val normalized = folders.mapNotNull { f ->
            val keys = f.sourceKeys.map(::normalizeHomeKey).filter { it.isNotBlank() }.distinct()
            if (keys.isEmpty()) null else f.copy(
                name = f.name.trim().take(20).ifEmpty { "文件夹" },
                sourceKeys = keys,
                lastActiveKey = f.lastActiveKey?.let(::normalizeHomeKey)?.takeIf { it in keys } ?: keys.first(),
            )
        }
        // 空列表也照写：同步结果里没有文件夹即表示全部删除
        homeFolders = normalized
        writeFolders(normalized)
    }

    fun moveSourceToFolder(sourceKey: String, folderId: String) {
        val norm = normalizeHomeKey(sourceKey)
        if (homeFolders.none { it.id == folderId }) return
        val next = homeFolders.mapNotNull { f ->
            if (f.id == folderId) {
                val keys = (f.sourceKeys.filterNot { it == norm } + norm).distinct()
                f.copy(sourceKeys = keys, lastActiveKey = norm)
            } else {
                val rem = f.sourceKeys.filterNot { it == norm }
                if (rem.isEmpty()) null else f.copy(sourceKeys = rem, lastActiveKey = f.lastActiveKey?.takeIf { it in rem } ?: rem.first())
            }
        }
        homeFolders = next
        writeFolders(next)
        setHomeHidden(norm, false)
    }

    fun removeSourceFromFolder(sourceKey: String) {
        val norm = normalizeHomeKey(sourceKey)
        val next = homeFolders.mapNotNull { f ->
            if (norm !in f.sourceKeys) f
            else {
                val rem = f.sourceKeys.filterNot { it == norm }
                if (rem.isEmpty()) null else f.copy(sourceKeys = rem, lastActiveKey = f.lastActiveKey?.takeIf { it in rem } ?: rem.first())
            }
        }
        if (next != homeFolders) {
            val aliveTokens = next.map { "folder:${it.id}" }.toSet()
            homeFolders = next
            writeFolders(next)
            val cleanedOrder = homeOrder.filter { !it.startsWith("folder:") || it in aliveTokens }
            if (cleanedOrder != homeOrder) {
                homeOrder = cleanedOrder
                writeStringList(KEY_HOME_ORDER, cleanedOrder)
            }
        }
    }

    fun setFolderLastActive(folderId: String, sourceKey: String) {
        val norm = normalizeHomeKey(sourceKey)
        val next = homeFolders.map { f ->
            if (f.id == folderId && f.lastActiveKey != norm) f.copy(lastActiveKey = norm) else f
        }
        if (next != homeFolders) {
            homeFolders = next
            writeFolders(next)
        }
    }

    fun dissolveFolder(folderId: String, foldMembers: Boolean = false) {
        val target = homeFolders.firstOrNull { it.id == folderId } ?: return
        val next = homeFolders.filterNot { it.id == folderId }
        homeFolders = next
        unlockedFolderIds = unlockedFolderIds - folderId
        writeFolders(next)
        val token = "folder:$folderId"
        val curOrder = homeOrder.toMutableList()
        val pos = curOrder.indexOf(token)
        if (pos >= 0) {
            curOrder.removeAt(pos)
            val toInsert = target.sourceKeys.filterNot { it in curOrder }
            curOrder.addAll(pos.coerceAtMost(curOrder.size), toInsert)
            homeOrder = curOrder
            writeStringList(KEY_HOME_ORDER, curOrder)
        }
        if (foldMembers) setHomeHiddenBatch(target.sourceKeys, true)
    }

    fun markFolderUnlocked(folderId: String, unlocked: Boolean = true) {
        unlockedFolderIds = if (unlocked) unlockedFolderIds + folderId else unlockedFolderIds - folderId
    }

    fun relockFolders() {
        if (unlockedFolderIds.isNotEmpty()) unlockedFolderIds = emptySet()
    }

    fun pinTopBarToken(token: String, visibleTokens: List<String>) {
        val next = listOf(token) + visibleTokens.filterNot { it == token }
        if (!token.startsWith("folder:")) setHomeHidden(token, false)
        updateHomeOrder(next)
    }

    fun isPinnedSearch(sourceKey: String): Boolean = sourceKey in pinnedSearchSources

    fun togglePinnedSearch(sourceKey: String) {
        val next = if (sourceKey in pinnedSearchSources) pinnedSearchSources - sourceKey else listOf(sourceKey) + pinnedSearchSources
        pinnedSearchSources = next
        writeStringList(KEY_PINNED_SEARCH, next)
    }

    fun setPinnedSearchSourcesBulk(list: List<String>) {
        pinnedSearchSources = list.distinct()
        writeStringList(KEY_PINNED_SEARCH, pinnedSearchSources)
    }

    private fun readFolders(): List<HomeFolder> = runCatching {
        val arr = org.json.JSONArray(sp.getString(KEY_HOME_FOLDERS, "[]") ?: "[]")
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val name = o.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                val ks = o.optJSONArray("sourceKeys")?.let { ka ->
                    (0 until ka.length()).mapNotNull { ka.optString(it).takeIf(String::isNotBlank)?.let(::normalizeHomeKey) }.distinct()
                }.orEmpty()
                if (ks.isEmpty()) continue
                val last = o.optString("lastActiveKey").takeIf { it.isNotBlank() }?.let(::normalizeHomeKey)
                add(HomeFolder(id = id, name = name, icon = o.optString("icon", "folder").ifBlank { "folder" }, sourceKeys = ks, lastActiveKey = last ?: ks.first(), locked = o.optBoolean("locked", false)))
            }
        }
    }.getOrDefault(emptyList())

    private fun writeFolders(list: List<HomeFolder>) {
        val arr = org.json.JSONArray()
        for (f in list) {
            arr.put(org.json.JSONObject()
                .put("id", f.id)
                .put("name", f.name)
                .put("icon", f.icon)
                .put("sourceKeys", org.json.JSONArray(f.sourceKeys))
                .put("lastActiveKey", f.lastActiveKey ?: "")
                .put("locked", f.locked))
        }
        sp.edit().putString(KEY_HOME_FOLDERS, arr.toString()).apply()
    }

    /** U30：读模块文件夹；损坏/缺失时回落默认分组（读入后归一化）。 */
    private fun readNavFolders(): List<ModuleFolder> = runCatching {
        val arr = org.json.JSONArray(sp.getString(KEY_NAV_FOLDERS, "[]") ?: "[]")
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val name = o.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                val keys = o.optJSONArray("moduleKeys")?.let { ka ->
                    (0 until ka.length()).mapNotNull { ka.optString(it).takeIf(String::isNotBlank) }
                }.orEmpty()
                add(ModuleFolder(id = id, name = name, moduleKeys = keys))
            }
        }.let { ModuleSystem.normalize(it) }
    }.getOrDefault(ModuleSystem.defaultFolders())

    private fun writeNavFolders(list: List<ModuleFolder>) {
        val arr = org.json.JSONArray()
        for (f in list) {
            arr.put(org.json.JSONObject()
                .put("id", f.id)
                .put("name", f.name)
                .put("moduleKeys", org.json.JSONArray(f.moduleKeys)))
        }
        sp.edit().putString(KEY_NAV_FOLDERS, arr.toString()).apply()
    }

    private fun readStringMap(key: String): Map<String, String> = runCatching {
        val obj = org.json.JSONObject(sp.getString(key, "{}") ?: "{}")
        val out = LinkedHashMap<String, String>()
        val iter = obj.keys()
        while (iter.hasNext()) {
            val k = iter.next()
            val v = obj.optString(k).trim()
            if (k.isNotBlank() && v.isNotBlank()) out[normalizeHomeKey(k)] = v
        }
        out
    }.getOrDefault(emptyMap())

    private fun writeStringMap(key: String, map: Map<String, String>) {
        val obj = org.json.JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        sp.edit().putString(key, obj.toString()).apply()
    }

    companion object {
        private const val KEY_ADULT_CHANNELS = "stv.sources.adultChannels"
        private const val KEY_ADULT_MANGA = "stv.sources.adultManga"
        private const val KEY_ADULT_HUANGGUO = "stv.sources.huangguo"
        private const val KEY_SOURCE_LOCK = "stv.sources.lock"
        private const val KEY_HOME_ORDER = "stv.home.sourceOrder"
        private const val KEY_HOME_HIDDEN = "stv.home.hiddenSources"
        private const val KEY_HOME_FOLDERS = "stv.home.folders"
        private const val KEY_NAV_HIDDEN = "stv.nav.hiddenModules"
        private const val KEY_NAV_FOLDERS = "stv.nav.moduleFolders"
        private const val KEY_HOME_ALIASES = "stv.home.sourceAliases"
        private const val KEY_PINNED_SEARCH = "stv.search.pinnedSources"
        private const val KEY_LIVE_FAVORITES = "stv.live.favChannels"

        fun normalizeHomeKey(raw: String): String {
            val t = raw.trim()
            if (t.startsWith("folder:")) return t
            if (t.startsWith("site:")) return t.removePrefix("site:")
            if (t.startsWith("builtin:")) return t.removePrefix("builtin:")
            if (t.startsWith("plugin:")) return t
            if (t in setOf("hongguo", "channels", "manga", "novel", "music")) return t
            return "plugin:$t"
        }
    }

    fun playerDeviceOverride(): Pair<String, String>? {
        val s = sp.getString("hg.purePlayerDevice", null) ?: return null
        val p = s.split(",", limit = 2).map { it.trim() }
        return if (p.size == 2 && p[0].isNotEmpty() && p[1].isNotEmpty()) p[0] to p[1] else null
    }

    fun setPlayerDeviceOverride(did: String?, iid: String?) {
        if (did.isNullOrBlank() || iid.isNullOrBlank()) sp.edit().remove("hg.purePlayerDevice").apply()
        else sp.edit().putString("hg.purePlayerDevice", "$did,$iid").apply()
    }

    /** Developer option: let the player/media download follow the system proxy (default off = iOS parity). */
    var playerUsesSystemProxy: Boolean
        get() = sp.getBoolean("dev.playerSystemProxy", false)
        set(v) { sp.edit().putBoolean("dev.playerSystemProxy", v).apply(); app.iduanju.core.hongguo.HGNet.playerUsesSystemProxy = v }

    var adStripEnabled: Boolean
        get() = sp.getBoolean("stv.hls.adstrip", sp.getBoolean("adStrip", true))
        set(v) { sp.edit().putBoolean("stv.hls.adstrip", v).apply() }

    var prefetchEnabled: Boolean
        get() = sp.getBoolean("prefetchEnabled", true)
        set(v) { sp.edit().putBoolean("prefetchEnabled", v).apply() }

    var playbackCacheMB: Int
        get() = sp.getInt("playbackCacheMB", 600).coerceIn(100, 2000)
        set(v) { sp.edit().putInt("playbackCacheMB", v.coerceIn(100, 2000)).apply() }

    /**
     * U17：长视频字节预算预缓冲（对标 iOS `BufferSettings`，键名与 iOS 相同）。只管长视频在
     * 同一条流内向前预取多少字节；短剧预算为 0，仍走下一集预取。预算与 [playbackCacheMB]
     * 分开算：后者是播放器缓存上限，前者是长视频预缓冲的独立磁盘池（`LongVideoCache`，2 GB LRU）。
     */
    var longVideoPrefetchMB: Int
        get() = app.iduanju.core.playback.PrefetchSettings.sanitize(sp.getInt(app.iduanju.core.playback.PrefetchSettings.KEY, app.iduanju.core.playback.PrefetchSettings.DEFAULT_MB))
        set(v) { sp.edit().putInt(app.iduanju.core.playback.PrefetchSettings.KEY, app.iduanju.core.playback.PrefetchSettings.sanitize(v)).apply() }

    var danmakuArea: Float
        get() = sp.getFloat("danmakuArea", 1f / 3f)
        set(v) { sp.edit().putFloat("danmakuArea", v).apply() }
}
