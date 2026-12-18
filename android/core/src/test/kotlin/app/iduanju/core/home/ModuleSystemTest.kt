package app.iduanju.core.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleSystemTest {

    @Test fun `default folders group category under video and music novel manga under other`() {
        val folders = ModuleSystem.defaultFolders()
        assertEquals(listOf("影视", "其他"), folders.map { it.name })
        assertEquals(listOf("category"), folders[0].moduleKeys)
        assertEquals(listOf("music", "novel", "manga"), folders[1].moduleKeys)
    }

    @Test fun `visible order pins home first and profile last and skips hidden`() {
        val order = ModuleSystem.visibleOrder(ModuleSystem.defaultFolders(), setOf("music"))
        assertEquals(listOf("home", "category", "novel", "manga", "profile"), order)
    }

    @Test fun `visible order ignores hidden fixed modules`() {
        // 首页/我的固定显示：即使调用方误传隐藏也不生效。
        val order = ModuleSystem.visibleOrder(ModuleSystem.defaultFolders(), setOf("home", "profile", "novel"))
        assertEquals(listOf("home", "category", "music", "manga", "profile"), order)
    }

    @Test fun `normalize drops unknown keys and fixed modules and fills missing ones`() {
        val folders = listOf(
            ModuleFolder("sys_other", "其他", listOf("music", "bogus", "home", "music")),
            ModuleFolder("sys_video", "影视", listOf("category")),
        )
        val norm = ModuleSystem.normalize(folders)
        assertEquals(listOf("music", "novel", "manga"), norm.first { it.id == "sys_other" }.moduleKeys)
        assertEquals(listOf("category"), norm.first { it.id == "sys_video" }.moduleKeys)
    }

    @Test fun `normalize empty list returns defaults`() {
        assertEquals(ModuleSystem.defaultFolders(), ModuleSystem.normalize(emptyList()))
    }

    @Test fun `move within folder swaps neighbours and stops at edges`() {
        val folders = ModuleSystem.defaultFolders()
        val moved = ModuleSystem.moveWithinFolder(folders, "sys_other", "novel", up = true)
        assertEquals(listOf("novel", "music", "manga"), moved[1].moduleKeys)
        val atTop = ModuleSystem.moveWithinFolder(folders, "sys_other", "music", up = true)
        assertEquals(folders, atTop)
        val atBottom = ModuleSystem.moveWithinFolder(folders, "sys_other", "manga", up = false)
        assertEquals(folders, atBottom)
    }

    @Test fun `move folder swaps order and stops at edges`() {
        val folders = ModuleSystem.defaultFolders()
        val moved = ModuleSystem.moveFolder(folders, "sys_other", up = true)
        assertEquals(listOf("其他", "影视"), moved.map { it.name })
        assertEquals(folders, ModuleSystem.moveFolder(folders, "sys_video", up = true))
    }

    @Test fun `move to folder removes from old and appends to target`() {
        val folders = ModuleSystem.defaultFolders()
        val moved = ModuleSystem.moveToFolder(folders, "manga", "sys_video")
        assertEquals(listOf("category", "manga"), moved[0].moduleKeys)
        assertEquals(listOf("music", "novel"), moved[1].moduleKeys)
        // 固定模块、不存在的目标、不存在的模块都不动。
        assertEquals(folders, ModuleSystem.moveToFolder(folders, "home", "sys_video"))
        assertEquals(folders, ModuleSystem.moveToFolder(folders, "manga", "nope"))
        assertEquals(folders, ModuleSystem.moveToFolder(folders, "bogus", "sys_video"))
    }

    @Test fun `create rename delete folder rules`() {
        var folders = ModuleSystem.defaultFolders()
        folders = ModuleSystem.createFolder(folders, "  追剧  ")
        assertEquals(3, folders.size)
        assertEquals("追剧", folders.last().name)
        assertTrue(folders.last().moduleKeys.isEmpty())
        assertEquals(folders, ModuleSystem.createFolder(folders, "   "))
        val newId = folders.last().id
        folders = ModuleSystem.renameFolder(folders, newId, "我的分组")
        assertEquals("我的分组", folders.last().name)
        assertEquals(folders, ModuleSystem.renameFolder(folders, newId, "  "))
        // 空文件夹可删，非空拒绝。
        folders = ModuleSystem.deleteFolder(folders, newId)
        assertEquals(2, folders.size)
        assertEquals(folders, ModuleSystem.deleteFolder(folders, "sys_other"))
        assertEquals(folders, ModuleSystem.deleteFolder(folders, "nope"))
    }

    @Test fun `folderOf finds the folder holding a module`() {
        val folders = ModuleSystem.defaultFolders()
        assertEquals("影视", ModuleSystem.folderOf(folders, "category")?.name)
        assertEquals("其他", ModuleSystem.folderOf(folders, "manga")?.name)
        assertEquals(null, ModuleSystem.folderOf(folders, "home"))
        assertEquals(null, ModuleSystem.folderOf(folders, "bogus"))
    }
}
