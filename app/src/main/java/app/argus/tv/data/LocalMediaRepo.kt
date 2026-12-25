package app.argus.tv.data

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class LocalVideoItem(
    val title: String,
    val path: String,
    val fileUri: String,
    val sizeLabel: String,
    val sourceLabel: String
)

/**
 * Lightweight local USB & internal storage video scanner for Android TV projectors.
 * Scans Movies, Download, DCIM, and any mounted USB drives under /storage/.
 */
object LocalMediaRepo {
    private val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "ts", "flv", "wmv", "mpg", "mpeg")
    private const val MAX_DEPTH = 3
    private const val MAX_ITEMS = 80

    suspend fun scanVideos(): List<LocalVideoItem> = withContext(Dispatchers.IO) {
        val roots = mutableListOf<Pair<File, String>>()
        runCatching {
            val ext = Environment.getExternalStorageDirectory()
            if (ext != null && ext.exists()) {
                roots.add(File(ext, "Movies") to "Movies")
                roots.add(File(ext, "Download") to "Downloads")
                roots.add(File(ext, "DCIM") to "DCIM")
                roots.add(File(ext, "Video") to "Video")
            }
        }
        // Mounted USB drives on Android TV / projector firmware
        runCatching {
            File("/storage").listFiles()?.forEach { dir ->
                val n = dir.name
                if (dir.isDirectory && n != "emulated" && n != "self" && dir.canRead()) {
                    roots.add(dir to "USB")
                }
            }
        }

        val seen = HashSet<String>()
        val results = mutableListOf<LocalVideoItem>()
        for ((root, label) in roots) {
            if (!root.exists() || !root.canRead()) continue
            walkDir(root, label, 0, seen, results)
            if (results.size >= MAX_ITEMS) break
        }
        results.sortedWith(compareBy<LocalVideoItem> { if (it.sourceLabel == "USB") 0 else 1 }.thenBy { it.title.lowercase(Locale.ROOT) })
    }

    private fun walkDir(
        dir: File,
        sourceLabel: String,
        depth: Int,
        seen: MutableSet<String>,
        out: MutableList<LocalVideoItem>
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_ITEMS) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (f in children) {
            if (out.size >= MAX_ITEMS) break
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                if (f.name.equals("Android", ignoreCase = true)) continue
                walkDir(f, sourceLabel, depth + 1, seen, out)
            } else if (f.isFile) {
                val ext = f.extension.lowercase(Locale.ROOT)
                if (ext !in VIDEO_EXTS) continue
                if (AdultContentFilter.isAdultText(f.name)) continue
                val abs = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                if (!seen.add(abs)) continue
                val cleanTitle = f.nameWithoutExtension
                    .replace(Regex("[._]+"), " ")
                    .trim()
                    .ifBlank { f.name }
                out.add(
                    LocalVideoItem(
                        title = cleanTitle,
                        path = abs,
                        fileUri = f.toURI().toString(),
                        sizeLabel = formatSize(f.length()),
                        sourceLabel = sourceLabel
                    )
                )
            }
        }
    }

    private fun formatSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            mb >= 1024.0 -> String.format(Locale.US, "%.1f GB", mb / 1024.0)
            mb >= 1.0 -> "${mb.toInt()} MB"
            else -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
        }
    }
}
