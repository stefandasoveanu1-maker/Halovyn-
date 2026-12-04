package app.halovyn.visualizer

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.util.Locale

object AacProbe {
    @JvmStatic fun likely(context: Context, uri: Uri): Boolean {
        var head: ByteArray = ByteArray(12)
        try {
        context.getContentResolver().openFileDescriptor(uri, "r")?.use { fd ->
                if (fd == null) {
                    return false
                }
                var `in`: FileInputStream = FileInputStream(fd.getFileDescriptor())
                var read: Int = `in`.read(head)
                if (read >= 2 && (((head[0]).toInt() and 0xFF)) == 0xFF && (((head[1]).toInt() and 0xF6)) == 0xF0) {
                    return true
                }
                return read >= 8 && (head[4]).toInt() == ('f').code && (head[5]).toInt() == ('t').code && (head[6]).toInt() == ('y').code && (head[7]).toInt() == ('p').code
        }
        return false
        } catch (ignored: Exception) {
            return false
        }
    }
    @JvmStatic fun hardware(mime: String): String {
        var list: MediaCodecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var software: String? = null
        for (info in list.getCodecInfos()) {
            if (info.isEncoder() || !supports(info, mime)) {
                continue
            }
            if (!softwareOnly(info)) {
                return info.getName()
            }
            if (software == null) {
                software = info.getName()
            }
        }
        return software ?: ""
    }
    @JvmStatic private fun supports(info: MediaCodecInfo, mime: String): Boolean {
        for (type in info.getSupportedTypes()) {
            if (type.equals(mime, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
    @JvmStatic private fun softwareOnly(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            return info.isSoftwareOnly()
        }
        var name: String = info.getName().lowercase(Locale.US)
        return name.contains("google") || name.contains("ffmpeg") || name.contains(".sw") || name.startsWith("c2.android")
    }
}
