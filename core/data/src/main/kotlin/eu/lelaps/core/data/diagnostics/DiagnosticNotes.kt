package eu.lelaps.core.data.diagnostics

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Note
import eu.lelaps.core.common.NoteBook
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 31: Lelaps' own technical notes (info, warnings, errors; never other apps' logs), scrubbed, kept in the app's
 * private files for [NoteBook.KEEP_DAYS] days, at most [NoteBook.MAX_NOTES]. Never sent by themselves: only inside a
 * diagnostic report the user sees and sends with feedback. Excluded from backups (data_extraction_rules.xml).
 */
@Singleton
class DiagnosticNotes
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val file = File(File(context.filesDir, "diagnostics"), "notes.txt")
        private val book = NoteBook()
        private val writer = Executors.newSingleThreadExecutor(::thread)
        private val loaded = AtomicBoolean(false)
        private val pending = AtomicBoolean(false)

        /** Called by the log sink from any thread; the file is written later on one background thread. */
        fun record(
            level: Log.Level,
            tag: String,
            message: String,
            error: Throwable?,
        ) {
            if (level == Log.Level.DEBUG) return
            book.add(Note.of(System.currentTimeMillis(), level, tag, message, error))
            if (pending.compareAndSet(false, true)) {
                writer.execute {
                    pending.set(false)
                    ensureLoaded()
                    write()
                }
            }
        }

        fun recent(): List<Note> {
            ensureLoaded()
            return book.recent(System.currentTimeMillis())
        }

        fun clear() {
            book.clear()
            writer.execute { write() }
        }

        /** Notes from before this start are read once, then kept in memory. */
        @Synchronized
        private fun ensureLoaded() {
            if (!loaded.compareAndSet(false, true)) return
            val earlier = book.recent(System.currentTimeMillis())
            try {
                if (file.exists()) book.load(file.readText(), System.currentTimeMillis())
            } catch (e: IOException) {
                // Not through Log: this class is the log sink's own store.
                android.util.Log.w(TAG, "notes not readable: ${e.javaClass.simpleName}")
            }
            earlier.forEach(book::add)
        }

        private fun write() {
            try {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "notes.tmp")
                tmp.writeText(book.save())
                if (!tmp.renameTo(file)) {
                    file.delete()
                    tmp.renameTo(file)
                }
            } catch (e: IOException) {
                android.util.Log.w(TAG, "notes not saved: ${e.javaClass.simpleName}")
            }
        }

        private companion object {
            const val TAG = "Lelaps/Notes"

            fun thread(r: Runnable) = Thread(r, "lelaps-notes").apply { isDaemon = true }
        }
    }

/** Builds the diagnostic report (app module: it sees every protection). */
interface DiagnosticReport {
    /** The exact text that is shown to the user and, if they choose, sent. */
    suspend fun build(): String

    /** Deletes the kept technical notes. */
    fun clearNotes()
}
