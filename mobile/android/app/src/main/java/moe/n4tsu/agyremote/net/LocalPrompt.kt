package moe.n4tsu.agyremote.net

import java.io.File
import java.nio.file.Files
import java.util.Base64
import org.json.JSONArray

/** PRoot bind-mounts the app home at the same absolute path, but not Android cacheDir. */
internal class LocalPrompt(
    private val home: File,
    private val defaultPrompt: String = "Describe the attached image.",
) : AutoCloseable {
    private val files = mutableListOf<File>()
    val imagePaths: List<String> get() = files.map { it.absolutePath }

    fun prepare(text: String, attachments: JSONArray): String {
        val lines = mutableListOf(text)
        for (i in 0 until attachments.length()) {
            val item = attachments.getJSONObject(i)
            if (item.optString("kind") != "image") {
                val path = item.optString("path").ifBlank { item.optString("name") }
                if (path.isNotBlank() && !text.contains("@$path")) lines.add("@$path")
                continue
            }
            val data = item.getString("data")
            require(data.length in 1..16_777_216)
            val bytes = Base64.getDecoder().decode(data)
            val ext = when {
                bytes.size > 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() -> ".jpg"
                bytes.size > 8 && bytes[0] == 0x89.toByte() && String(bytes, 1, 3) == "PNG" -> ".png"
                bytes.size > 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WEBP" -> ".webp"
                else -> error("Invalid image")
            }
            home.mkdirs()
            check(!Files.isSymbolicLink(home.toPath()))
            // Ignore untrusted filenames. Each request owns only its random files.
            val file = File.createTempFile(".agy-photo-", ext, home)
            files.add(file)
            file.writeBytes(bytes)
        }
        return lines.joinToString("\n").trim().ifEmpty {
            if (files.isEmpty()) "" else defaultPrompt
        }
    }

    override fun close() {
        files.forEach { it.delete() }
        files.clear()
    }
}
