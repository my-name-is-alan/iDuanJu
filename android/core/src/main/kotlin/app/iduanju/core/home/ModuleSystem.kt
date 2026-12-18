package app.iduanju.core.home

/**
 * U30 底部导航模块体系（删除“频道”模块后，首页右上角按钮改名“模块”）。
 *
 * - 模块 = 底部导航栏的一项：首页（固定）、找剧、音乐、小说、漫画、我的（固定）。
 *   首页与我的固定显示（隐藏首页就没有落脚页，隐藏我的就进不了设置），其余四项可隐藏/显示。
 * - 文件夹 = 模块的分组展示。默认两个：影视（找剧）、其他（音乐、小说、漫画）；
 *   短剧文件夹是首页片源分组（顶栏文件夹 / 工作台“短剧”分组，沿用既有 HomeFolder 体系），
 *   不在导航模块文件夹里——短剧片源不是导航模块。
 * - 底部导航按文件夹顺序渲染：首页固定首位，我的固定末位，中间按文件夹顺序、可隐藏。
 *
 * 纯数据模型，无 Android 框架依赖，可 JVM 单测。
 */
enum class NavModule(val key: String, val label: String, val fixed: Boolean) {
    HOME("home", "首页", true),
    CATEGORY("category", "找剧", false),
    MUSIC("music", "音乐", false),
    NOVEL("novel", "小说", false),
    MANGA("manga", "漫画", false),
    PROFILE("profile", "我的", true);

    companion object {
        fun byKey(key: String): NavModule? = entries.firstOrNull { it.key == key }

        /** 可移动（即可隐藏/换文件夹）的模块。 */
        val movable: List<NavModule> get() = entries.filter { !it.fixed }
    }
}

/** 一个模块文件夹：只装可移动模块；首页/我的固定，不进文件夹。 */
data class ModuleFolder(
    val id: String,
    val name: String,
    val moduleKeys: List<String>,
) {
    companion object {
        const val VIDEO_ID = "sys_video"
        const val OTHER_ID = "sys_other"
    }
}

object ModuleSystem {

    /** 默认分组：影视（找剧）、其他（音乐、小说、漫画）。 */
    fun defaultFolders(): List<ModuleFolder> = listOf(
        ModuleFolder(ModuleFolder.VIDEO_ID, "影视", listOf(NavModule.CATEGORY.key)),
        ModuleFolder(ModuleFolder.OTHER_ID, "其他", listOf(NavModule.MUSIC.key, NavModule.NOVEL.key, NavModule.MANGA.key)),
    )

    /**
     * 归一化：每个可移动模块恰好出现一次；丢掉未知 key 与固定模块；
     * 缺失的模块补进“其他”（没有“其他”则新建一个）；空列表返回默认分组。
     */
    fun normalize(folders: List<ModuleFolder>): List<ModuleFolder> {
        if (folders.isEmpty()) return defaultFolders()
        val seen = HashSet<String>()
        val cleaned = folders.mapNotNull { f ->
            val keys = f.moduleKeys.filter { k ->
                val m = NavModule.byKey(k)
                m != null && !m.fixed && seen.add(k)
            }
            if (f.name.isBlank()) null else f.copy(moduleKeys = keys)
        }
        val missing = NavModule.movable.map { it.key }.filter { it !in seen }
        if (missing.isEmpty()) return cleaned.ifEmpty { defaultFolders() }
        val otherIdx = cleaned.indexOfFirst { it.id == ModuleFolder.OTHER_ID }
        return if (otherIdx >= 0) {
            cleaned.mapIndexed { i, f -> if (i == otherIdx) f.copy(moduleKeys = f.moduleKeys + missing) else f }
        } else {
            cleaned + ModuleFolder(ModuleFolder.OTHER_ID, "其他", missing)
        }
    }

    /** 底部导航顺序：首页首位、我的末位，中间按文件夹顺序，跳过隐藏项。 */
    fun visibleOrder(folders: List<ModuleFolder>, hidden: Set<String>): List<String> {
        val norm = normalize(folders)
        val middle = norm.flatMap { it.moduleKeys }.filter { it !in hidden }
        return listOf(NavModule.HOME.key) + middle + listOf(NavModule.PROFILE.key)
    }

    /** 文件夹内上/下移一位；到顶/到底不动。 */
    fun moveWithinFolder(folders: List<ModuleFolder>, folderId: String, key: String, up: Boolean): List<ModuleFolder> =
        folders.map { f ->
            if (f.id != folderId) return@map f
            val idx = f.moduleKeys.indexOf(key)
            val swap = if (up) idx - 1 else idx + 1
            if (idx < 0 || swap < 0 || swap >= f.moduleKeys.size) return@map f
            val next = f.moduleKeys.toMutableList()
            val tmp = next[idx]; next[idx] = next[swap]; next[swap] = tmp
            f.copy(moduleKeys = next)
        }

    /** 文件夹整体上/下移一位；到顶/到底不动。 */
    fun moveFolder(folders: List<ModuleFolder>, folderId: String, up: Boolean): List<ModuleFolder> {
        val idx = folders.indexOfFirst { it.id == folderId }
        val swap = if (up) idx - 1 else idx + 1
        if (idx < 0 || swap < 0 || swap >= folders.size) return folders
        val next = folders.toMutableList()
        val tmp = next[idx]; next[idx] = next[swap]; next[swap] = tmp
        return next
    }

    /** 把模块移入另一个文件夹（追加到末尾）；目标不存在或模块不存在则不动。 */
    fun moveToFolder(folders: List<ModuleFolder>, key: String, targetFolderId: String): List<ModuleFolder> {
        if (NavModule.byKey(key)?.fixed != false) return folders
        if (folders.none { it.id == targetFolderId }) return folders
        if (folders.none { key in it.moduleKeys }) return folders
        return folders.map { f ->
            when {
                f.id == targetFolderId -> f.copy(moduleKeys = (f.moduleKeys.filterNot { it == key } + key))
                else -> f.copy(moduleKeys = f.moduleKeys.filterNot { it == key })
            }
        }
    }

    /** 新建文件夹（空名不动）；id 为 m_ + 8 位随机串。 */
    fun createFolder(folders: List<ModuleFolder>, name: String): List<ModuleFolder> {
        val clean = name.trim().take(20)
        if (clean.isEmpty()) return folders
        val id = "m_" + java.util.UUID.randomUUID().toString().replace("-", "").take(8)
        return normalize(folders) + ModuleFolder(id, clean, emptyList())
    }

    /** 重命名文件夹（空名不动）。 */
    fun renameFolder(folders: List<ModuleFolder>, folderId: String, name: String): List<ModuleFolder> {
        val clean = name.trim().take(20)
        if (clean.isEmpty()) return folders
        return folders.map { if (it.id == folderId) it.copy(name = clean) else it }
    }

    /** 仅空文件夹可删；非空或不存在返回原样。 */
    fun deleteFolder(folders: List<ModuleFolder>, folderId: String): List<ModuleFolder> {
        val target = folders.firstOrNull { it.id == folderId } ?: return folders
        if (target.moduleKeys.isNotEmpty()) return folders
        return folders.filterNot { it.id == folderId }
    }

    /** 模块所在文件夹（固定模块返回 null）。 */
    fun folderOf(folders: List<ModuleFolder>, key: String): ModuleFolder? =
        folders.firstOrNull { key in it.moduleKeys }
}
