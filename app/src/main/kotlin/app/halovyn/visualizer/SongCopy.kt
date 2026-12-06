package app.halovyn.visualizer

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

object SongCopy {
    private val LOCK = Any()
    @JvmStatic fun ensure(context: Context, uri: Uri?, name: String): File {
        if (uri == null) {
            throw IOException("empty")
        }
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            var direct: File = File(uri.getPath())
            if (direct.isFile() && (direct.length()).toLong() > 0L) {
                return direct
            }
        }
        var dir: File = File(context.getFilesDir(), "songs")
        synchronized(LOCK) {
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw IOException("dir")
            }
            var out: File = File(dir, SongName.file(uri.toString()) + SongName.ext(name))
            if (out.isFile() && (out.length()).toLong() > 0L) {
                return out
            }
            var part: File = File(dir, (out.getName()).toString() + ".part")
            try {
            val source: InputStream = context.getContentResolver().openInputStream(uri) ?: throw IOException("stream")
            source.use { `in` ->
                    FileOutputStream(part, false).use { raw ->
                            var buf: ByteArray = ByteArray(65536)
                            var n: Int = 0
                            var total: Long = 0L
                            while ((run { n = `in`.read(buf); n }) > 0) {
                                raw.write(buf, 0, n)
                                total += (n).toLong()
                            }
                            if (total <= 0L) {
                                throw IOException("empty")
                            }
                    }
            }
            } catch (failed: IOException) {
                if (part.exists() && !part.delete()) {
                    part.deleteOnExit()
                }
                throw failed
            }
            if (out.exists() && !out.delete()) {
                throw IOException("replace")
            }
            if (!part.renameTo(out)) {
                throw IOException("rename")
            }
            return out
        }
    }
}
