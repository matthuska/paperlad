package io.github.matthuska.paperlad.data.uploads

import java.io.File

/** Rules for files shared into paperlad: which ones Paperless takes, and what to call them. */
object SharedFiles {
    /** File types Paperless consumes out of the box, by MIME type. */
    private val EXTENSIONS = mapOf(
        "application/pdf" to "pdf",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/webp" to "webp",
        "image/tiff" to "tiff",
        "image/gif" to "gif",
    )

    private val UNSAFE = Regex("""[/\\:*?"<>|\p{Cntrl}]""")

    /**
     * The extension to store a shared file under, or null if Paperless wouldn't
     * take it. Trusts the MIME type, then falls back to the file's own name
     * (some apps share everything as application/octet-stream).
     */
    fun extensionFor(mimeType: String?, displayName: String?): String? {
        EXTENSIONS[mimeType?.lowercase()]?.let { return it }
        val ext = displayName?.substringAfterLast('.', "")?.lowercase()
        return when (ext) {
            "jpeg" -> "jpg"
            "tif" -> "tiff"
            in EXTENSIONS.values -> ext
            else -> null
        }
    }

    /**
     * A file in [dir] named after the shared file, so Paperless's default title
     * is the original name. Adds " (2)", " (3)", … rather than overwrite a file
     * that's still waiting to upload.
     */
    fun targetFile(dir: File, displayName: String?, extension: String, fallbackName: String): File {
        val base = displayName
            ?.let { if (it.contains('.')) it.substringBeforeLast('.') else it }
            ?.replace(UNSAFE, "_")
            ?.trim()
            ?.trimStart('.')
            ?.take(120)
            ?.ifBlank { null }
            ?: fallbackName
        var file = File(dir, "$base.$extension")
        var n = 2
        while (file.exists()) file = File(dir, "$base ($n).$extension").also { n++ }
        return file
    }
}
