package com.mynotch.companion

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

data class LogicalDriveInfo(
    val letter: String,
    val rootId: String,
    val rootPath: String,
    val label: String,
    val driveType: String,
    val freeBytes: Long,
    val totalBytes: Long,
) {
    fun usedBytes(): Long = (totalBytes - freeBytes).coerceAtLeast(0L)

    fun usedFraction(): Float {
        if (totalBytes <= 0L) return 0f
        return (usedBytes().toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun storageSummary(): String {
        if (totalBytes <= 0L) {
            return when (driveType.lowercase(Locale.US)) {
                "network" -> "Network location"
                "cdrom" -> "Optical drive"
                else -> "Storage info unavailable"
            }
        }
        return "${ThisPcParser.formatBytesCompact(freeBytes)} free of ${ThisPcParser.formatBytesCompact(totalBytes)}"
    }
}

data class QuickAccessShortcut(
    val id: String,
    val label: String,
    val path: String,
    val exists: Boolean,
)

data class ThisPcRootsSnapshot(
    val drives: List<LogicalDriveInfo>,
    val quickAccess: List<QuickAccessShortcut>,
    val route: String = "",
)

data class PcFilesBreadcrumb(
    val label: String,
    val root: String,
    val relPath: String,
)

class ProtectedFolderException(message: String) : IOException(message)

object ThisPcParser {
    fun defaultQuickAccess(): List<QuickAccessShortcut> = listOf(
        QuickAccessShortcut("desktop", "Desktop", "", true),
        QuickAccessShortcut("downloads", "Downloads", "", true),
        QuickAccessShortcut("documents", "Documents", "", true),
        QuickAccessShortcut("pictures", "Pictures", "", true),
        QuickAccessShortcut("user_profile", "User Profile", "", true),
    )

    fun parseRootsJson(json: String, route: String = ""): ThisPcRootsSnapshot {
        val o = JSONObject(json)
        val drivesArr = o.optJSONArray("drives") ?: JSONArray()
        val drives = ArrayList<LogicalDriveInfo>(drivesArr.length())
        for (i in 0 until drivesArr.length()) {
            val d = drivesArr.optJSONObject(i) ?: continue
            val letter = d.optString("letter", "").trim()
            val rootId = d.optString("root_id", "").trim().ifBlank {
                val ch = letter.trimEnd(':', '\\', '/').uppercase(Locale.US)
                if (ch.length == 1) "drive:$ch" else ""
            }
            if (rootId.isBlank()) continue
            val driveType = d.optString("drive_type", "fixed").trim().ifBlank { "fixed" }
            val fallbackLabel = when (driveType.lowercase(Locale.US)) {
                "removable" -> "Removable Drive"
                "network" -> "Network Drive"
                "cdrom" -> "Optical Drive"
                "ramdisk" -> "RAM Disk"
                else -> "Local Disk"
            }
            drives.add(
                LogicalDriveInfo(
                    letter = letter.ifBlank { rootId.removePrefix("drive:") + ":" },
                    rootId = rootId,
                    rootPath = d.optString("root_path", ""),
                    label = d.optString("label", fallbackLabel).ifBlank { fallbackLabel },
                    driveType = driveType,
                    freeBytes = d.optLong("free_bytes", 0L).coerceAtLeast(0L),
                    totalBytes = d.optLong("total_bytes", 0L).coerceAtLeast(0L),
                ),
            )
        }

        val qaArr = o.optJSONArray("quick_access") ?: JSONArray()
        val quickAccess = ArrayList<QuickAccessShortcut>(qaArr.length())
        for (i in 0 until qaArr.length()) {
            val q = qaArr.optJSONObject(i) ?: continue
            val id = q.optString("id", "").trim()
            if (id.isBlank()) continue
            quickAccess.add(
                QuickAccessShortcut(
                    id = id,
                    label = q.optString("label", id.replaceFirstChar { it.uppercaseChar() }),
                    path = q.optString("path", ""),
                    exists = q.optBoolean("exists", true),
                ),
            )
        }
        return ThisPcRootsSnapshot(
            drives = drives,
            quickAccess = if (quickAccess.isNotEmpty()) quickAccess else defaultQuickAccess(),
            route = route,
        )
    }

    fun parseEntriesJson(json: String): List<PcFileEntry> {
        val o = JSONObject(json)
        if (!o.optBoolean("ok", false)) {
            val err = o.optString("error", "Failed listing PC folder")
            throw IOException(err)
        }
        val arr = o.optJSONArray("entries") ?: JSONArray()
        val out = ArrayList<PcFileEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            out.add(
                PcFileEntry(
                    name = e.optString("name", ""),
                    relPath = e.optString("rel_path", ""),
                    size = e.optLong("size", 0L),
                    modifiedSec = e.optLong("modified", 0L),
                    isDir = e.optBoolean("is_dir", false),
                    ext = e.optString("ext", ""),
                ),
            )
        }
        return out
    }

    fun classifyHttpError(status: Int, bodyText: String, pathAndQuery: String): IOException {
        val parsedMsg = runCatching { JSONObject(bodyText).optString("error", "") }
            .getOrDefault("")
            .trim()
        return if (status == 403) {
            val msg = parsedMsg.ifBlank { "Protected system folder — Windows denied access" }
            ProtectedFolderException(msg)
        } else {
            val msg = parsedMsg.ifBlank { "PC HTTP $status on $pathAndQuery" }
            IOException(msg)
        }
    }

    fun buildBreadcrumbs(
        root: String,
        currentPath: String,
        drives: List<LogicalDriveInfo>,
        quickAccess: List<QuickAccessShortcut>,
    ): List<PcFilesBreadcrumb> {
        val out = mutableListOf(PcFilesBreadcrumb("This PC", "this_pc", ""))
        val normRoot = root.trim()
        if (normRoot.isEmpty() || normRoot.equals("this_pc", ignoreCase = true) || normRoot.equals("roots", ignoreCase = true)) {
            return out
        }

        val rootLabel = drives.firstOrNull { it.rootId.equals(normRoot, ignoreCase = true) }?.letter
            ?: quickAccess.firstOrNull { it.id.equals(normRoot, ignoreCase = true) }?.label
            ?: when {
                normRoot.startsWith("drive:", ignoreCase = true) -> normRoot.substringAfter(':').uppercase(Locale.US) + ":"
                normRoot.equals("user_profile", ignoreCase = true) -> "User Profile"
                else -> normRoot.replaceFirstChar { it.uppercaseChar() }
            }
        out.add(PcFilesBreadcrumb(rootLabel, normRoot, ""))

        val cleanRel = currentPath.trim().replace('\\', '/').trim('/')
        if (cleanRel.isNotEmpty()) {
            val acc = StringBuilder()
            for (seg in cleanRel.split('/')) {
                if (seg.isBlank()) continue
                if (acc.isNotEmpty()) acc.append('/')
                acc.append(seg)
                out.add(PcFilesBreadcrumb(seg, normRoot, acc.toString()))
            }
        }
        return out
    }

    fun formatBytesCompact(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b >= 1_099_511_627_776L -> String.format(Locale.US, "%.2f TB", b / 1_099_511_627_776.0)
            b >= 1_073_741_824L -> String.format(Locale.US, "%.1f GB", b / 1_073_741_824.0)
            b >= 1_048_576L -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
            b >= 1_024L -> String.format(Locale.US, "%.1f KB", b / 1_024.0)
            else -> "$b B"
        }
    }
}
