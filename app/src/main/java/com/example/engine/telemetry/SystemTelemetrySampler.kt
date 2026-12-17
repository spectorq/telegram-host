package com.example.engine.telemetry

import android.net.TrafficStats
import android.os.Debug
import android.os.Environment
import android.os.Process
import android.os.StatFs
import com.example.core.model.TelemetrySnapshot
import java.io.File
import kotlin.math.max

class SystemTelemetrySampler {

    private var lastCpuTimeNs: Long = -1L
    private var lastWallTimeNs: Long = -1L
    private var sessionStartTrafficBytes: Long = currentUidTrafficBytes()

    private val cpuSeries = ArrayDeque<Float>()
    private val ramSeries = ArrayDeque<Float>()
    private val trafficSeries = ArrayDeque<Float>()
    private val diskSeries = ArrayDeque<Float>()
    private val healthSeries = ArrayDeque<Float>()

    private var lastProjectScanDir: String = ""
    private var lastProjectScanTime: Long = 0L
    private var cachedFolderBytes: Long = 0L

    fun resetSessionTraffic() {
        sessionStartTrafficBytes = currentUidTrafficBytes()
    }

    fun sample(projectDir: String?, isBotRunning: Boolean): TelemetrySnapshot {
        val cpuPct = sampleCpuPercent()
        val ramMb = sampleRamMb()
        val trafficMb = sampleTrafficSessionMb()
        val folderMb = sampleFolderSizeMb(projectDir)
        val diskFreeGb = sampleDiskFreeGb(projectDir)

        pushSeries(cpuSeries, (cpuPct / 100f).coerceIn(0.04f, 1f))
        pushSeries(ramSeries, (ramMb / 512f).coerceIn(0.08f, 1f))
        pushSeries(trafficSeries, ((trafficMb % 50f) / 50f).coerceIn(0.04f, 1f))
        val folderRatio = (folderMb / 256f).coerceIn(0.06f, 1f)
        pushSeries(diskSeries, folderRatio)
        val healthPoint = if (isBotRunning) {
            (0.62f + (0.28f - (cpuPct / 300f))).coerceIn(0.35f, 0.96f)
        } else {
            0.12f
        }
        pushSeries(healthSeries, healthPoint)

        return TelemetrySnapshot(
            cpuPercent = cpuPct,
            ramMb = ramMb,
            trafficSessionMb = trafficMb,
            folderSizeMb = folderMb,
            diskFreeGb = diskFreeGb,
            cpuHistory = cpuSeries.toList(),
            ramHistory = ramSeries.toList(),
            trafficHistory = trafficSeries.toList(),
            diskHistory = diskSeries.toList(),
            healthHistory = healthSeries.toList()
        )
    }

    private fun pushSeries(queue: ArrayDeque<Float>, value: Float) {
        if (queue.isEmpty()) {
            repeat(8) { queue.addLast(value * (0.85f + it * 0.02f)) }
        }
        queue.addLast(value)
        while (queue.size > 16) queue.removeFirst()
    }

    private fun sampleCpuPercent(): Float {
        val nowWall = System.nanoTime()
        val nowCpu = Debug.threadCpuTimeNanos().takeIf { it > 0 }
            ?: (Process.getElapsedCpuTime() * 1_000_000L)
        if (lastWallTimeNs <= 0L || lastCpuTimeNs <= 0L) {
            lastWallTimeNs = nowWall
            lastCpuTimeNs = nowCpu
            return 0f
        }
        val wallDelta = max(1L, nowWall - lastWallTimeNs)
        val cpuDelta = max(0L, nowCpu - lastCpuTimeNs)
        lastWallTimeNs = nowWall
        lastCpuTimeNs = nowCpu
        val cores = max(1, Runtime.getRuntime().availableProcessors())
        return ((cpuDelta.toFloat() / wallDelta.toFloat()) * 100f / cores).coerceIn(0f, 100f)
    }

    private fun sampleRamMb(): Float {
        val memInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memInfo)
        val totalPssKb = memInfo.totalPss
        if (totalPssKb > 0) return totalPssKb / 1024f
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
    }

    private fun currentUidTrafficBytes(): Long {
        val uid = Process.myUid()
        val rx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
        val tx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
        return rx + tx
    }

    private fun sampleTrafficSessionMb(): Float {
        val delta = (currentUidTrafficBytes() - sessionStartTrafficBytes).coerceAtLeast(0L)
        return delta / (1024f * 1024f)
    }

    private fun sampleFolderSizeMb(projectDir: String?): Float {
        if (projectDir.isNullOrBlank()) return 0f
        val now = System.currentTimeMillis()
        if (projectDir != lastProjectScanDir || now - lastProjectScanTime > 12_000L) {
            lastProjectScanDir = projectDir
            lastProjectScanTime = now
            cachedFolderBytes = computeDirBytesBounded(File(projectDir))
        }
        return cachedFolderBytes / (1024f * 1024f)
    }

    private fun computeDirBytesBounded(dir: File): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        var total = 0L
        var count = 0
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty() && count < 4000) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.name == "__pycache__" || child.name == ".git") continue
                count++
                if (child.isDirectory) {
                    stack.addLast(child)
                } else {
                    total += child.length()
                }
            }
        }
        return total
    }

    private fun sampleDiskFreeGb(projectDir: String?): Float {
        return runCatching {
            val target = projectDir?.takeIf { File(it).exists() }
                ?: Environment.getExternalStorageDirectory().absolutePath
            val stat = StatFs(target)
            stat.availableBytes / (1024f * 1024f * 1024f)
        }.getOrDefault(0f)
    }
}
