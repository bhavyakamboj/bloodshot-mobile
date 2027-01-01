package studio.bloodshot.export

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.GpuHeadroomParams
import android.os.PowerManager
import android.os.SystemClock
import android.os.health.SystemHealthManager
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** One look at the phone. Shares go from 0 to 1. [gpu] is null if the phone doesn't tell. Memory is in bytes. */
data class Load(val cpu: Float, val gpu: Float?, val memory: Long, val memoryTotal: Long, val studioMemory: Long, val heat: Int) { val memoryShare get() = memory.toFloat() / memoryTotal }

/**
 * Looks at the phone once a second while somebody wants to know: the settings screen, or a render.
 * Android lets an app see only its own processor use. That includes the render workers, which are processes of the studio.
 */
class Monitor(private val ctx: Context) {
    private val loads = MutableStateFlow<List<Load>>(emptyList())
    /** The last minute, oldest first. */
    val recent: StateFlow<List<Load>> = loads
    val cores = Os.sysconf(OsConstants._SC_NPROCESSORS_CONF).toInt()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var users = 0; private var job: Job? = null

    /** Watches until the returned function is called. [each] gets every new look. */
    fun watch(each: (Load) -> Unit = {}): () -> Unit {
        synchronized(this) { if (users++ == 0) { loads.value = emptyList(); job = scope.launch { run() } } }
        val mine = scope.launch { loads.collect { it.lastOrNull()?.let(each) } }; var on = true
        return { synchronized(this) { if (on) { on = false; mine.cancel(); if (--users == 0) job?.cancel() } } }
    }

    private suspend fun run() {
        var before = processes(); var at = SystemClock.elapsedRealtimeNanos()
        while (true) {
            delay(1000)
            val now = processes(); val t = SystemClock.elapsedRealtimeNanos()
            val ticks = now.entries.sumOf { (pid, p) -> p.ticks - (before[pid]?.takeIf { it.born == p.born }?.ticks ?: 0) }
            val cpu = ticks / TICKS.toFloat() / ((t - at) / 1e9f) / cores
            before = now; at = t
            val m = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            loads.value = (loads.value + Load(cpu.coerceIn(0f, 1f), gpu(t), m.totalMem - m.availMem, m.totalMem, now.values.sumOf { it.memory }, ctx.getSystemService(PowerManager::class.java).currentThermalStatus)).takeLast(SPAN)
        }
    }

    private class Proc(val ticks: Long, val born: String, val memory: Long)

    /** All processes of the studio. Android hides those of other apps. */
    private fun processes(): Map<Int, Proc> = File("/proc").list().orEmpty().mapNotNull { it.toIntOrNull() }.mapNotNull { pid -> runCatching {
        val s = File("/proc/$pid/stat").readText().substringAfterLast(") ").split(' '); val m = File("/proc/$pid/statm").readText().trim().split(' ')
        pid to Proc(s[11].toLong() + s[12].toLong(), s[19], (m[1].toLong() - m[2].toLong()) * PAGE)
    }.getOrNull() }.toMap()

    // Phone makers put the load in different files, and not every phone lets apps read its file. Newer Android versions also offer it themselves.
    private val file by lazy { listOf("/sys/kernel/gpu/gpu_busy", "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage").firstOrNull { busy(it) != null } }
    private fun busy(path: String) = runCatching { Regex("\\d+").find(File(path).readText())?.value?.toFloat()?.div(100) }.getOrNull()
    private var asked = 0L; private var last: Float? = null

    private fun gpu(t: Long): Float? {
        file?.let { return busy(it)?.coerceIn(0f, 1f) }
        if (Build.VERSION.SDK_INT < 36) return null
        return runCatching {
            val s = ctx.getSystemService(SystemHealthManager::class.java)
            if ((t - asked) / 1_000_000 >= s.gpuHeadroomMinIntervalMillis) { asked = t; last = s.getGpuHeadroom(GpuHeadroomParams.Builder().setCalculationType(GpuHeadroomParams.GPU_HEADROOM_CALCULATION_TYPE_AVERAGE).build()).takeIf { !it.isNaN() }?.let { (1 - it / 100).coerceIn(0f, 1f) } }
            last
        }.getOrNull()
    }

    companion object { const val SPAN = 60; private val TICKS = Os.sysconf(OsConstants._SC_CLK_TCK); private val PAGE = Os.sysconf(OsConstants._SC_PAGESIZE) }
}
