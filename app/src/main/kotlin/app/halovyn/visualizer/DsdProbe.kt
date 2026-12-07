package app.halovyn.visualizer

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileInputStream

object DsdProbe {
    @JvmStatic fun likely(context: Context, uri: Uri): Boolean {
        try {
        context.getContentResolver().openFileDescriptor(uri, "r")?.use { fd ->
                if (fd == null) {
                    return false
                }
                var mark: ByteArray = ByteArray(4)
                FileInputStream(fd.getFileDescriptor())?.use { `in` ->
                        if (HeadFill.fill(`in`, mark) != 4) {
                            return false
                        }
                }
                return (mark[0]).toInt() == ('D').code && (mark[1]).toInt() == ('S').code && (mark[2]).toInt() == ('D').code && (mark[3]).toInt() == (' ').code || (mark[0]).toInt() == ('F').code && (mark[1]).toInt() == ('R').code && (mark[2]).toInt() == ('M').code && (mark[3]).toInt() == ('8').code
        }
        return false
        } catch (ignored: Exception) {
            return false
        }
    }
}
