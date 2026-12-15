// CardDock 修改了此 Mika 源文件。修改记录见本仓库的 Git 历史。
package com.wangzan101.mika.cap.sandbox

import android.content.Context
import com.wangzan101.mika.core.workspace.WorkspaceFileGate
import com.wangzan101.mika.task.DockRoutes
import java.io.File
import java.security.MessageDigest
import com.wangzan101.mika.core.workspace.SandboxTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 沙箱在宿主上的目录:`files/sandbox/` 下的根文件系统、工作区、技能、/proc 替身;PRoot 的临时目录在缓存里;
 * 可执行文件只在 [nativeDir](安卓 10 起数据目录里的文件不能 execve)。
 */
class SandboxDirs internal constructor(
    val root: File, val tmp: File, val nativeDir: File,
    /** 宿主侧读写这些目录(沙箱碰得到)都过它;手机上是 [AndroidFdSys.gate],JVM 测试传按路径的那份。 */
    val gate: WorkspaceFileGate,
    /** 往这棵树里写都先拿它的许可;手机上是进程里那一份([SandboxOwner]),测试自己给一份。不设默认:私有的一份锁不住别人。 */
    val tree: SandboxTree,
    /** 运行环境共享。卡坞按本机空间保存工作区，随对话带入，清理时只能枚举本空间。 */
    val work: File = File(root, "work"),
) {
    constructor(context: Context, gate: WorkspaceFileGate = AndroidFdSys.gate) : this(
        File(context.filesDir, "sandbox"), File(context.cacheDir, "proot-tmp"), File(context.applicationInfo.nativeLibraryDir),
        gate, SandboxOwner.of(context).sandboxTree,
        (context.applicationContext as? DockRoutes.Host)?.let { File(context.filesDir, it.routePrefix + "dock-work") }
            ?: File(context.filesDir, "sandbox/work"),
    )

    val rootfs: File get() = File(root, "rootfs")
    val skills: File get() = File(root, "skills")
    val procStandIns: File get() = File(root, "proc")

    /** 一个对话一个工作区:简单名字的 ID 为 c-<ID>,其余为 h-<哈希>(不让 ID 拼出别的路径,两类也不会撞名)。 */
    fun workspace(conversationId: String): File = File(work, dirName(conversationId))

    fun lib(name: String): File = File(nativeDir, name)

    /**
     * 删、换沙箱里的命令写得到的整棵目录(工作区、运行环境)都经这里:拿着 [tree] 的独占许可在 IO 线程里做,
     * 等在跑的命令和别的写入都结束才开始,做完之前新的命令、导入也等着,免得一边删一边有人往里写。
     * 代价:删一个大目录要多久,所有对话的沙箱命令就要等多久。等许可时情况可能变了(比如对话又有了任务),
     * 要看的条件在 [block] 里拿到许可后再查。
     */
    suspend fun <T> exclusiveWrite(block: suspend () -> T): T = tree.exclusive { withContext(Dispatchers.IO) { block() } }

    /** 删掉对话 [conversationId] 的整个工作区(按句柄删、不跟进链接,见 [exclusiveWrite])。 */
    suspend fun deleteWorkspace(conversationId: String) = deleteWorkDir(workspace(conversationId).name)

    /** 删掉 `work/` 下名为 [dirName] 的工作区。 */
    suspend fun deleteWorkDir(dirName: String) = exclusiveWrite { gate.deleteTree(work, dirName) }

    /**
     * 绑定前把要绑的目录都建好:源目录不存在时 PRoot 会往标准错误写一句警告,
     * 而标准错误并进了命令输出,模型会看到。技能目录还没同步时就是空目录。
     */
    fun ensureBindSources(workspace: File) {
        for (d in listOf(workspace, skills, tmp)) d.mkdirs()
    }

    private fun dirName(id: String): String =
        if (SAFE_ID.matches(id)) "c-$id"
        else "h-" + MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

    private companion object {
        val SAFE_ID = Regex("^[A-Za-z0-9_-]{1,100}$")
    }
}
