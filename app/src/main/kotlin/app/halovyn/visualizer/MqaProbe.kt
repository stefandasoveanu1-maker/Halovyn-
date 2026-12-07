package app.halovyn.visualizer

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.nio.channels.FileChannel

object MqaProbe {
    @JvmStatic fun likely(context: Context, uri: Uri): Boolean {
        try {
        context.getContentResolver().openFileDescriptor(uri, "r")?.use { fd ->
                if (fd == null) {
                    return false
                }
                FileInputStream(fd.getFileDescriptor())?.use { stream ->
                        var channel: FileChannel = stream.getChannel()
                        var mark: ByteArray = ByteArray(12)
                        if (HeadFill.fill(channel, mark) < 12) {
                            return false
                        }
                        if ((mark[0]).toInt() == ('f').code && (mark[1]).toInt() == ('L').code && (mark[2]).toInt() == ('a').code && (mark[3]).toInt() == ('C').code) {
                            return flac(channel)
                        }
                        if ((mark[0]).toInt() == ('R').code && (mark[1]).toInt() == ('I').code && (mark[2]).toInt() == ('F').code && (mark[3]).toInt() == ('F').code) {
                            return wav(channel)
                        }
                        return false
                }
        }
        return false
        } catch (ignored: Exception) {
            return false
        } catch (ignored: OutOfMemoryError) {
            // Sonda rulează pe un fir separat (halovyn-mqa), fără altă plasă: pe telefoanele cu 1–2 GB RAM
            // o alocare refuzată nu trebuie să închidă aplicația, ci doar să nu mai arate semnul MQA.
            return false
        }
    }
    @JvmStatic private fun flac(channel: FileChannel): Boolean {
        channel.position(4)
        for (block in 0 until 12) {
            var head: ByteArray = ByteArray(4)
            if (!read(channel, head)) {
                return false
            }
            var last: Boolean = (((head[0]).toInt() and 0x80)) != 0
            var type: Int = ((head[0]).toInt() and 0x7F)
            var length: Int = (((((((head[1]).toInt() and 255)) shl 16)) or (((((head[2]).toInt() and 255)) shl 8))) or (((head[3]).toInt() and 255)))
            if (length < 0 || length > 1000000) {
                return false
            }
            if (type == 4) {
                var data: ByteArray = ByteArray(length)
                if (!read(channel, data)) {
                    return false
                }
                var text: String = String(data, StandardCharsets.ISO_8859_1).lowercase()
                return text.contains("mqa")
            }
            channel.position(channel.position() + length)
            if (last) {
                break
            }
        }
        return false
    }
    @JvmStatic private fun wav(channel: FileChannel): Boolean {
        channel.position(12)
        var end: Long = (Math.min(channel.size(), 262144)).toLong()
        while ((channel.position() + 8).toLong() <= end) {
            var head: ByteArray = ByteArray(8)
            if (!read(channel, head)) {
                return false
            }
            var size: Int = ((((((head[4]).toInt() and 255)) or (((((head[5]).toInt() and 255)) shl 8))) or (((((head[6]).toInt() and 255)) shl 16))) or (((((head[7]).toInt() and 255)) shl 24)))
            if (size < 0) {
                return false
            }
            var id: String = String(head, 0, 4, StandardCharsets.US_ASCII)
            if ("data".equals(id)) {
                return false
            }
            var take: Int = Math.min(size, 65536)
            var body: ByteArray = ByteArray(take)
            if (take > 0 && !read(channel, body)) {
                return false
            }
            if (String(body, StandardCharsets.ISO_8859_1).lowercase().contains("mqa")) {
                return true
            }
            var next: Long = (channel.position() + Math.max(0, size - take) + ((size and 1))).toLong()
            if (next <= channel.position()) {
                return false
            }
            channel.position(next)
        }
        return false
    }
    @JvmStatic private fun read(channel: FileChannel, dest: ByteArray): Boolean {
        return HeadFill.exact(channel, dest)
    }
}
