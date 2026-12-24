package com.androidworkspace.runtime

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE
import java.nio.file.attribute.PosixFilePermission.OWNER_READ
import java.security.MessageDigest
import java.util.UUID

/** Cache for ARM64 executables used via PRoot. No external storage or direct exec from app data. */
internal object PluginCliCache {
    const val MAX_BYTES = 128L * 1024 * 1024
    // SHA-256 of the actual Linux ARM64 executables, distinct from the gh archive checksum.
    val pinned = mapOf(
        "gh-2.103.3" to "a82a52e1bbe05bcd485f8cbbd5aa67e11a76fce6bdad394a2d179e1c24cfe367",
        "gdrive-1015343799" to "577fdee8a52e1b392580ad90c2c6f0d35df0cfc2c62bd19be6fbf635274a9483",
        "gsheets-1015343799" to "1c140c9b6c31529fbdd354c3313a566065483f2b031280fe81c11ec2faee675b",
        "gdocs-1015343799" to "1ce4753ef75418234288081c6bbb417aae26b5baee6d1190b8624602eee58b1a",
        "gslides-1015343799" to "6260942e3e2555a2d15db86a14de8fd31f78a0c9642bc3b71e62924be139fc91",
        "gmail-1015343799" to "323875e59aefe575b3789b5a3c4038a508f8a71d581d8fbd9c3b31b3a535d9b5",
        "gcalendar-1015343799" to "9f20eb09dd394717f1c98d36adbea82d975bfd9a4bf7b8b84cc454f694a296cb",
    )

    fun directory(root: File, relativePath: String): File {
        var dir = root
        for (name in relativePath.split('/')) {
            require(name.isNotBlank() && name != "." && name != "..")
            dir = File(dir, name)
            if (!dir.exists()) dir.mkdir()
            check(Files.isDirectory(dir.toPath(), NOFOLLOW_LINKS)) { "Invalid plugin directory" }
        }
        return dir
    }

    /** Reject bad architectures, truncated segments and glibc's PT_INTERP even on a cache hit. */
    fun isStaticArm64(file: File): Boolean = runCatching {
        if (!Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) || file.length() !in 120..MAX_BYTES) return false
        RandomAccessFile(file, "r").use { input ->
            val buf = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
            input.readFully(buf.array())
            if (buf.getInt(0) != 0x464c457f || buf.get(4).toInt() != 2 || buf.get(5).toInt() != 1 ||
                buf.get(6).toInt() != 1 || buf.getShort(16).toInt() !in 2..3 || buf.getShort(18).toInt() != 183 ||
                buf.getInt(20) != 1 || buf.getShort(52).toInt() != 64 || buf.getShort(54).toInt() != 56
            ) return false
            val offset = buf.getLong(32)
            val count = buf.getShort(56).toInt()
            val length = input.length()
            if (count !in 1..128 || offset !in 64..(length - 56L * count)) return false
            input.seek(offset)
            var executable = false
            repeat(count) {
                input.readFully(buf.array(), 0, 56)
                val type = buf.getInt(0)
                if (type == 3) return false
                val start = buf.getLong(8)
                val size = buf.getLong(32)
                if (start !in 0..length || size !in 0..(length - start)) return false
                if (type == 1) {
                    if (buf.getLong(40) < size) return false
                    if (buf.getInt(4) and 1 != 0 && size > 0) executable = true
                }
            }
            executable
        }
    }.getOrDefault(false)

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun download(url: String, dest: File, allowRedirects: Boolean = false) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 90_000
            conn.instanceFollowRedirects = allowRedirects
            conn.setRequestProperty("Accept-Encoding", "identity")
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            val size = conn.contentLengthLong
            check(size == -1L || size in 1..MAX_BYTES) { "Invalid download size" }
            var total = 0L
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        check(total <= MAX_BYTES) { "Invalid download size" }
                        out.write(buf, 0, n)
                    }
                    out.fd.sync()
                }
            }
            check(total > 1_000_000L && (size == -1L || total == size)) { "Truncated CLI download" }
        } finally {
            conn.disconnect()
        }
    }

    private fun makeExecutable(file: File) {
        // The guest needs the mode bits. Android can still deny direct execve by the host.
        Files.setPosixFilePermissions(file.toPath(), setOf(OWNER_READ, OWNER_EXECUTE))
        val mode = Files.getPosixFilePermissions(file.toPath(), NOFOLLOW_LINKS)
        check(OWNER_READ in mode && OWNER_EXECUTE in mode) { "Permission denied setting CLI mode" }
    }

    /** The pinned versions have a built-in digest. For a newer official launcher, record
     * a digest on the first HTTPS fetch to detect subsequent local cache corruption. */
    @Synchronized
    fun prepare(target: File, fetch: (File) -> Unit): File {
        val pin = pinned[target.name]
        val sidecar = File(target.parentFile, ".${target.name}.sha256")
        val expected = pin ?: sidecar.takeIf {
            Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS) && it.length() == 64L
        }?.readText()
        if (expected != null && isStaticArm64(target) && sha256(target) == expected) {
            makeExecutable(target)
            return target
        }
        val tmp = File.createTempFile(".cli-", ".tmp", target.parentFile)
        try {
            fetch(tmp)
            check(tmp.length() > 1_000_000L && isStaticArm64(tmp)) { "Invalid static ARM64 CLI" }
            val digest = sha256(tmp)
            check(pin == null || digest == pin) { "CLI SHA-256 mismatch" }
            makeExecutable(tmp)
            Files.move(tmp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            if (pin == null) replaceText(sidecar, digest)
            return target
        } finally {
            tmp.delete()
        }
    }

    fun replaceText(file: File, text: String, executable: Boolean = false) {
        val tmp = File.createTempFile(".agy-", ".tmp", file.parentFile)
        try {
            tmp.writeText(text)
            if (executable) makeExecutable(tmp)
            Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    /** Preserve user-installed commands. Only maintain symbolic links created in app bin dirs. */
    fun link(target: File, link: File) {
        if (Files.exists(link.toPath(), NOFOLLOW_LINKS) && !Files.isSymbolicLink(link.toPath())) return
        val tmp = File(link.parentFile, ".link-${UUID.randomUUID()}").toPath()
        Files.createSymbolicLink(tmp, target.toPath())
        try {
            Files.move(tmp, link.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }
}
