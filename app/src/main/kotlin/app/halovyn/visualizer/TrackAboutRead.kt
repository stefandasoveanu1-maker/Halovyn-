package app.halovyn.visualizer

import android.content.ContentResolver
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns

// „Despre piesă” (din codul 106): citește datele fișierului piesei curente. Se cheamă DOAR pe un fir
// de fundal (FireStart.spawn), pentru că deschide fișierul și întreabă furnizorul (MediaStore, dosarul
// ales, Google Drive), ceea ce pe telefoanele lente sau pe cardul SD poate dura. Fiecare pas e prins
// separat: o coloană lipsă la un furnizor, un fișier șters, o permisiune retrasă (SecurityException)
// sau un decodor care nu cunoaște formatul doar lasă rândul acela gol, fără cădere.
class TrackAboutRead {
    var name: String = ""
    var ext: String = ""
    var mime: String = ""
    var rate: Int = 0
    var bits: Int = 0
    var channels: Int = 0
    var bitrate: Long = 0L
    var durationMs: Long = 0L
    var size: Long = -1L
    var folder: String = ""
    var source: String = ""

    companion object {
        // Antetul ajunge pentru FLAC (STREAMINFO), WAV (fmt) și AIFF (COMM): biți și frecvență pe toate versiunile.
        private const val HEAD: Int = 8192

        @JvmStatic fun read(app: Context, uri: Uri, shownName: String): TrackAboutRead {
            var out: TrackAboutRead = TrackAboutRead()
            out.name = shownName
            var scheme: String = uri.getScheme() ?: ""
            if (scheme == ContentResolver.SCHEME_FILE) {
                fileFacts(uri, out)
            } else if (scheme == ContentResolver.SCHEME_CONTENT) {
                providerFacts(app, uri, out)
            }
            if (out.ext.isEmpty()) {
                out.ext = extOf(uri.getLastPathSegment())
            }
            headFacts(app, uri, out)
            // DSF/DFF: decodorul telefonului nu le cunoaște (Halovyn le redă singur), deci nu-l mai întrebăm.
            if (!TrackAbout.ownFormat(out.ext)) {
                extractorFacts(app, uri, out)
                if (out.bitrate <= 0L || out.durationMs <= 0L || (out.bits <= 0 && Build.VERSION.SDK_INT >= 31)) {
                    retrieverFacts(app, uri, out)
                }
            }
            // Numele afișat poate fi un titlu („Piesă feat. Jo”), deci extensia lui e doar ultima variantă.
            if (out.ext.isEmpty() && out.mime.isEmpty()) {
                out.ext = extOf(out.name)
            }
            // Debitul mediu din mărime și durată, când fișierul nu-l spune (FLAC, WAV, unele MP3 VBR).
            if (out.bitrate <= 0L && out.size > 0L && out.durationMs >= 1000L) {
                out.bitrate = out.size * 8000L / out.durationMs
            }
            return out
        }

        @JvmStatic private fun extOf(name: String?): String {
            if (name == null) {
                return ""
            }
            var dot: Int = name.lastIndexOf('.')
            if (dot < 0 || dot >= name.length - 1 || name.length - dot > 6) {
                return ""
            }
            var end: String = name.substring(dot + 1)
            for (c in end) {
                if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9'))) {
                    return ""
                }
            }
            return end
        }

        @JvmStatic private fun fileFacts(uri: Uri, out: TrackAboutRead) {
            try {
                var path: String = uri.getPath() ?: return
                var file: java.io.File = java.io.File(path)
                if (file.isFile()) {
                    out.size = file.length()
                }
                out.folder = TrackAbout.folder(path)
                out.ext = extOf(file.getName())
            } catch (ignored: Throwable) {
            }
        }

        @JvmStatic private fun providerFacts(app: Context, uri: Uri, out: TrackAboutRead) {
            var resolver: ContentResolver = app.getContentResolver()
            var display: String? = column(resolver, uri, OpenableColumns.DISPLAY_NAME)
            if (display != null && !display.isEmpty()) {
                out.ext = extOf(display)
            }
            var size: String? = column(resolver, uri, OpenableColumns.SIZE)
            if (size != null) {
                try {
                    out.size = size.trim().toLong()
                } catch (ignored: NumberFormatException) {
                }
            }
            var authority: String = uri.getAuthority() ?: ""
            if (authority == MediaStore.AUTHORITY) {
                // Android 10+: RELATIVE_PATH („Music/Album/”); Android 7–9: calea întreagă din DATA.
                var where: String? = if (Build.VERSION.SDK_INT >= 29) column(resolver, uri, MediaStore.MediaColumns.RELATIVE_PATH) else null
                if (where == null || where.isEmpty()) {
                    @Suppress("DEPRECATION")
                    where = column(resolver, uri, MediaStore.MediaColumns.DATA)
                }
                out.folder = TrackAbout.folder(where)
                return
            }
            try {
                if (DocumentsContract.isDocumentUri(app, uri)) {
                    out.folder = TrackAbout.docFolder(DocumentsContract.getDocumentId(uri))
                }
            } catch (ignored: Throwable) {
            }
            if (out.folder.isEmpty()) {
                // Alt furnizor (Google Drive, alt manager de fișiere): se arată numele aplicației lui.
                out.source = providerLabel(app, authority)
            }
        }

        @JvmStatic private fun column(resolver: ContentResolver, uri: Uri, name: String): String? {
            try {
                resolver.query(uri, arrayOf(name), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        var at: Int = cursor.getColumnIndex(name)
                        if (at >= 0 && !cursor.isNull(at)) {
                            return cursor.getString(at)
                        }
                    }
                }
            } catch (ignored: Throwable) {
            }
            return null
        }

        @JvmStatic private fun providerLabel(app: Context, authority: String): String {
            if (authority.isEmpty()) {
                return ""
            }
            try {
                var pm: android.content.pm.PackageManager = app.getPackageManager()
                var info: android.content.pm.ProviderInfo = pm.resolveContentProvider(authority, 0) ?: return ""
                var label: CharSequence? = info.loadLabel(pm)
                if (label == null || label.length == 0 || label.toString() == authority) {
                    label = info.applicationInfo?.loadLabel(pm)
                }
                return if (label == null) "" else label.toString()
            } catch (ignored: Throwable) {
            }
            return ""
        }

        @JvmStatic private fun headFacts(app: Context, uri: Uri, out: TrackAboutRead) {
            try {
                app.getContentResolver().openInputStream(uri)?.use { input ->
                    var head: ByteArray = ByteArray(HEAD)
                    var got: Int = 0
                    while (got < HEAD) {
                        var n: Int = input.read(head, got, HEAD - got)
                        if (n <= 0) {
                            break
                        }
                        got += n
                    }
                    var info: HiRes.Info = HiRes.read(head, got)
                    if (info.rate > 0) {
                        out.rate = info.rate
                    }
                    if (info.bits > 0) {
                        out.bits = info.bits
                    }
                    if (info.rate <= 0) {
                        var dsd: IntArray = TrackAbout.dsf(head, got)
                        if (dsd[0] > 0) {
                            out.rate = dsd[0]
                            out.channels = dsd[1]
                        }
                    }
                }
            } catch (ignored: Throwable) {
            }
        }

        @JvmStatic private fun extractorFacts(app: Context, uri: Uri, out: TrackAboutRead) {
            var extractor: MediaExtractor? = null
            try {
                extractor = MediaExtractor()
                extractor.setDataSource(app, uri, null)
                for (i in 0 until extractor.getTrackCount()) {
                    var format: MediaFormat = extractor.getTrackFormat(i)
                    var mime: String = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (!mime.startsWith("audio/")) {
                        continue
                    }
                    out.mime = mime
                    if (out.rate <= 0 && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        out.rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        out.channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        out.bitrate = format.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
                    }
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        out.durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                    }
                    break
                }
            } catch (ignored: Throwable) {
            } finally {
                try {
                    extractor?.release()
                } catch (ignored: Throwable) {
                }
            }
        }

        @JvmStatic private fun retrieverFacts(app: Context, uri: Uri, out: TrackAboutRead) {
            var retriever: MediaMetadataRetriever? = null
            try {
                retriever = MediaMetadataRetriever()
                retriever.setDataSource(app, uri)
                if (out.bitrate <= 0L) {
                    out.bitrate = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE))
                }
                if (out.durationMs <= 0L) {
                    out.durationMs = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))
                }
                if (Build.VERSION.SDK_INT >= 31) {
                    if (out.bits <= 0) {
                        out.bits = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)).toInt()
                    }
                    if (out.rate <= 0) {
                        out.rate = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)).toInt()
                    }
                }
                if (out.mime.isEmpty()) {
                    out.mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: ""
                }
            } catch (ignored: Throwable) {
            } finally {
                try {
                    retriever?.release()
                } catch (ignored: Throwable) {
                }
            }
        }

        @JvmStatic private fun number(text: String?): Long {
            if (text == null) {
                return 0L
            }
            try {
                return text.trim().toLong()
            } catch (ignored: NumberFormatException) {
            }
            return 0L
        }
    }
}
