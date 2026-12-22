package eu.lelaps.feature.privacy

import android.Manifest
import android.app.usage.UsageStatsManager
import android.content.ContentResolver
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import eu.lelaps.core.common.Log
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/** plan F21: an app with camera / microphone / location access that the user did not open for a long time. */
data class UnusedAccess(
    val packageName: String,
    val label: String,
    val permissions: List<String>,
    /** Null = never used (in the last months). */
    val lastUsed: Long?,
)

object PermissionReview {
    val SENSITIVE =
        listOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
    private val UNUSED_MS = TimeUnit.DAYS.toMillis(90)

    /** Pure rule: unused when not opened in the last 90 days. */
    fun isUnused(
        lastUsed: Long?,
        now: Long,
    ): Boolean = lastUsed == null || now - lastUsed > UNUSED_MS

    fun find(
        context: Context,
        now: Long = System.currentTimeMillis(),
    ): List<UnusedAccess> {
        val pm = context.packageManager
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val usage =
            usm
                ?.queryAndAggregateUsageStats(now - TimeUnit.DAYS.toMillis(LOOK_BACK_DAYS), now)
                ?.mapValues { it.value.lastTimeUsed.takeIf { t -> t > 0 } }
                .orEmpty()
        val haveUsageData = usage.isNotEmpty()
        return installed(pm)
            .filter { p ->
                val info = p.applicationInfo
                info != null && info.flags and ApplicationInfo.FLAG_SYSTEM == 0 && p.packageName != context.packageName
            }.mapNotNull { p ->
                val requested = p.requestedPermissions ?: return@mapNotNull null
                val flags = p.requestedPermissionsFlags ?: return@mapNotNull null
                val granted =
                    requested.indices
                        .filter { flags[it] and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }
                        .map { requested[it] }
                        .filter { it in SENSITIVE }
                if (granted.isEmpty()) return@mapNotNull null
                val last = usage[p.packageName]
                if (!haveUsageData || !isUnused(last, now)) return@mapNotNull null
                UnusedAccess(p.packageName, pm.getApplicationLabel(p.applicationInfo!!).toString(), granted, last)
            }.sortedBy { it.label.lowercase() }
    }

    private fun installed(pm: PackageManager): List<PackageInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }

    private const val LOOK_BACK_DAYS = 180L
}

/** plan F22: removes location and other personal data from a photo before sharing. */
object PhotoCleaner {
    /** EXIF tags that reveal where, when, or with which device a photo was taken. */
    val TAGS_TO_REMOVE =
        listOf(
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD,
            ExifInterface.TAG_GPS_AREA_INFORMATION,
            ExifInterface.TAG_GPS_SPEED,
            ExifInterface.TAG_GPS_SPEED_REF,
            ExifInterface.TAG_GPS_IMG_DIRECTION,
            ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
            ExifInterface.TAG_GPS_DEST_LATITUDE,
            ExifInterface.TAG_GPS_DEST_LONGITUDE,
            ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_BODY_SERIAL_NUMBER,
            ExifInterface.TAG_CAMERA_OWNER_NAME,
            ExifInterface.TAG_LENS_SERIAL_NUMBER,
            ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_USER_COMMENT,
            ExifInterface.TAG_IMAGE_UNIQUE_ID,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME,
            ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_MAKER_NOTE,
            ExifInterface.TAG_XMP,
            ExifInterface.TAG_COPYRIGHT,
            ExifInterface.TAG_IMAGE_DESCRIPTION,
        )

    /** Photos cleaned from one share (security check M3: any app can send here). */
    const val MAX_PHOTOS = 50

    /** Largest photo copied, in bytes. */
    const val MAX_BYTES = 64L * 1024 * 1024

    /**
     * Copies [source] into the app cache, removes the tags, and returns a shareable content Uri. Null when the
     * photo cannot be read or cleaned: it is then never shared as "clean". Security check M3: any app can send
     * an address here, so every failure is caught (a crash also stopped website protection), and Lelaps' own
     * files are never read.
     */
    fun clean(
        context: Context,
        source: Uri,
        index: Int,
        maxBytes: Long = MAX_BYTES,
    ): Uri? {
        val file = cleanFile(context, source, index, maxBytes) ?: return null
        return try {
            FileProvider.getUriForFile(context, context.packageName + ".cleanphotos", file)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "cleaned photo not shareable: ${e.javaClass.simpleName}")
            file.delete()
            null
        }
    }

    /** The cleaned copy in the app cache, or null. */
    internal fun cleanFile(
        context: Context,
        source: Uri,
        index: Int,
        maxBytes: Long = MAX_BYTES,
    ): File? {
        // Only content:// from other apps; never file:// (could point at our own private files).
        if (source.scheme != ContentResolver.SCHEME_CONTENT || isOwn(context, source.authority)) return null
        val dir = File(context.cacheDir, "clean").apply { mkdirs() }
        val name = "photo_${System.nanoTime()}_$index"
        val raw = File(dir, "$name.raw")
        var target: File? = null
        try {
            val copied =
                context.contentResolver.openInputStream(source)?.use { input ->
                    raw.outputStream().use { copyAtMost(input, it, maxBytes) }
                }
            // L6: the file's own bytes say its format, never its name or type; unknown formats are not cleaned.
            val format = if (copied == true) raw.inputStream().use { ImageScrubber.formatOf(it) } else null
            if (format != null) {
                val out = File(dir, "$name.${format.extension}").also { target = it }
                if (raw.inputStream().use { ImageScrubber.scrub(it, out, format) }) {
                    if (format == ImageScrubber.Format.JPEG) removeTags(out)
                    return out
                }
            }
        } catch (e: Exception) {
            // Refused, broken, too big, or a format we cannot clean. No address or file name in the log.
            Log.w(TAG, "photo not cleaned: ${e.javaClass.simpleName}")
        } finally {
            raw.delete()
        }
        target?.delete()
        return null
    }

    private fun removeTags(file: File) {
        val exif = ExifInterface(file)
        TAGS_TO_REMOVE.forEach { exif.setAttribute(it, null) }
        // The embedded thumbnail can hold the uncropped photo: remove it.
        exif.setAttribute(ExifInterface.TAG_JPEG_INTERCHANGE_FORMAT, null)
        exif.setAttribute(ExifInterface.TAG_JPEG_INTERCHANGE_FORMAT_LENGTH, null)
        exif.saveAttributes()
    }

    /** One type for the share sheet: "image/jpeg" when all are JPEG. */
    fun mimeOf(cleaned: List<Uri>): String =
        cleaned
            .map { uri -> ImageScrubber.Format.entries.firstOrNull { uri.path.orEmpty().endsWith(".${it.extension}") } }
            .distinct()
            .singleOrNull()
            ?.mime ?: "image/*"

    /** An address of Lelaps itself ("10@" is another user's copy of the same provider). */
    private fun isOwn(
        context: Context,
        authority: String?,
    ): Boolean {
        val name = authority?.substringAfterLast('@') ?: return true
        if (name == context.packageName || name.startsWith(context.packageName + ".")) return true
        return try {
            context.packageManager.resolveContentProvider(name, 0)?.packageName == context.packageName
        } catch (e: RuntimeException) {
            Log.w(TAG, "provider check failed: ${e.javaClass.simpleName}")
            true
        }
    }

    /** False when [input] has more than [max] bytes. */
    private fun copyAtMost(
        input: InputStream,
        output: OutputStream,
        max: Long,
    ): Boolean {
        val buffer = ByteArray(BUFFER)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return true
            total += n
            if (total > max) return false
            output.write(buffer, 0, n)
        }
    }

    private const val TAG = "PhotoCleaner"
    private const val BUFFER = 64 * 1024

    fun hasLocation(exif: ExifInterface): Boolean = exif.latLong != null

    /** Deletes cleaned copies older than one hour (shared files need a short life only). */
    fun clearOld(context: Context) {
        val limit = System.currentTimeMillis() - 60 * 60 * 1000L
        File(context.cacheDir, "clean").listFiles()?.filter { it.lastModified() < limit }?.forEach { it.delete() }
    }
}

/** plan F24: GDPR "show me my data" / "delete my data" letters. */
object GdprLetter {
    enum class Kind { ACCESS, ERASURE }

    enum class Law { EU, UK }

    data class Input(
        val kind: Kind,
        val law: Law,
        val language: String,
        val company: String,
        val name: String,
        val contact: String,
        val extra: String = "",
    )

    fun subject(i: Input): String =
        when (i.language) {
            "el" ->
                if (i.kind == Kind.ACCESS) {
                    "Αίτημα πρόσβασης σε προσωπικά δεδομένα (άρθρο 15 ΓΚΠΔ)"
                } else {
                    "Αίτημα διαγραφής προσωπικών δεδομένων (άρθρο 17 ΓΚΠΔ)"
                }
            else -> {
                val law = if (i.law == Law.UK) "UK GDPR" else "GDPR"
                if (i.kind ==
                    Kind.ACCESS
                ) {
                    "Subject access request (Article 15 $law)"
                } else {
                    "Request for erasure (Article 17 $law)"
                }
            }
        }

    fun body(i: Input): String =
        if (i.language == "el") greek(i) else english(i)

    private fun greek(i: Input): String {
        val req =
            if (i.kind == Kind.ACCESS) {
                """
                Σύμφωνα με το άρθρο 15 του Γενικού Κανονισμού για την Προστασία Δεδομένων (ΕΕ) 2016/679, ζητώ να μου επιβεβαιώσετε αν επεξεργάζεστε προσωπικά μου δεδομένα και, αν ναι, να μου δώσετε:
                1. αντίγραφο όλων των προσωπικών δεδομένων μου,
                2. τους σκοπούς της επεξεργασίας,
                3. σε ποιους τα έχετε διαβιβάσει ή θα τα διαβιβάσετε,
                4. πόσο καιρό θα τα κρατήσετε,
                5. από πού τα πήρατε, αν δεν τα πήρατε από εμένα,
                6. αν γίνεται αυτοματοποιημένη λήψη αποφάσεων ή κατάρτιση προφίλ.
                """.trimIndent()
            } else {
                """
                Σύμφωνα με το άρθρο 17 του Γενικού Κανονισμού για την Προστασία Δεδομένων (ΕΕ) 2016/679, ζητώ να διαγράψετε χωρίς αδικαιολόγητη καθυστέρηση όλα τα προσωπικά δεδομένα που έχετε για μένα, και να ενημερώσετε όσους τα έχετε διαβιβάσει (άρθρο 19).
                Αν δεν μπορείτε να τα διαγράψετε όλα, εξηγήστε μου ποια κρατάτε και για ποιο νόμιμο λόγο.
                """.trimIndent()
            }
        return listOfNotNull(
            "Προς: ${i.company}",
            "",
            "Αξιότιμοι κύριοι/κυρίες,",
            "",
            req,
            i.extra.takeIf { it.isNotBlank() }?.let { "\nΣτοιχεία που μπορεί να σας βοηθήσουν να με βρείτε: $it" },
            "",
            "Παρακαλώ απαντήστε μέσα σε έναν μήνα, όπως ορίζει το άρθρο 12 παρ. 3 του ΓΚΠΔ. Αν δεν απαντήσετε, μπορώ να υποβάλω καταγγελία στην Αρχή Προστασίας Δεδομένων Προσωπικού Χαρακτήρα.",
            "",
            "Με εκτίμηση,",
            i.name,
            i.contact,
        ).joinToString("\n")
    }

    private fun english(i: Input): String {
        val law =
            if (i.law ==
                Law.UK
            ) {
                "the UK General Data Protection Regulation"
            } else {
                "the General Data Protection Regulation (EU) 2016/679"
            }
        val authority =
            if (i.law == Law.UK) "the Information Commissioner's Office (ICO)" else "the data protection authority"
        val req =
            if (i.kind == Kind.ACCESS) {
                """
                Under Article 15 of $law, I ask you to confirm whether you process my personal data and, if so, to give me:
                1. a copy of all my personal data,
                2. the purposes of the processing,
                3. the recipients to whom you have disclosed or will disclose it,
                4. how long you will keep it,
                5. where you got it, if not from me,
                6. whether you use automated decision-making or profiling.
                """.trimIndent()
            } else {
                """
                Under Article 17 of $law, I ask you to erase all personal data you hold about me without undue delay, and to inform any recipients of my data (Article 19).
                If you cannot erase all of it, please tell me which data you keep and the legal reason.
                """.trimIndent()
            }
        return listOfNotNull(
            "To: ${i.company}",
            "",
            "Dear Sir or Madam,",
            "",
            req,
            i.extra.takeIf { it.isNotBlank() }?.let { "\nDetails that may help you find my data: $it" },
            "",
            "Please reply within one month, as Article 12(3) requires. If you do not reply, I may complain to $authority.",
            "",
            "Yours faithfully,",
            i.name,
            i.contact,
        ).joinToString("\n")
    }
}
