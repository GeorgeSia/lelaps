package eu.lelaps.core.data.diagnostics

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Note
import eu.lelaps.core.common.NoteBook
import java.io.File
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.ThreadPoolExecutor.DiscardPolicy
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 31: Lelaps' own technical notes (info, warnings, errors; never other apps' logs), scrubbed, kept in the app's
 * private files for [NoteBook.KEEP_DAYS] days, at most [NoteBook.MAX_NOTES] (a repeated line is kept once with a count),
 * written at most every 15 s. Never sent by themselves: only inside a
 * diagnostic report the user sees and sends with feedback. Excluded from backups (data_extraction_rules.xml).
 */
@Singleton
class DiagnosticNotes
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val dir = File(context.filesDir, "diagnostics")
        private val file = File(dir, "notes.txt")
        private val tmp = File(dir, "notes.tmp")
        private val book = NoteBook()

        /**
         * All work on one background thread: the caller (maybe the website filter's packet loop) only queues the raw
         * line. A full queue drops lines instead of slowing Lelaps down.
         */
        private val worker =
            ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(QUEUE), ::thread, DiscardPolicy())
        private val saver = Executors.newSingleThreadScheduledExecutor(::thread)
        private var loaded = false
        private val saveSoon = AtomicBoolean(false)

        /** Called by the log sink from any thread. */
        fun record(
            level: Log.Level,
            tag: String,
            message: String,
            error: Throwable?,
        ) {
            if (level == Log.Level.DEBUG) return
            val time = System.currentTimeMillis()
            worker.execute {
                ensureLoaded()
                book.add(Note.of(time, level, tag, message, error))
                if (saveSoon.compareAndSet(false, true)) {
                    // At most one file write every SAVE_EVERY_S seconds, even when many lines come.
                    saver.schedule({ worker.execute(::save) }, SAVE_EVERY_S, TimeUnit.SECONDS)
                }
            }
        }

        /** The kept notes, after the lines still waiting in the queue. */
        fun recent(): List<Note> =
            try {
                worker
                    .submit<List<Note>> {
                        ensureLoaded()
                        book.recent(System.currentTimeMillis())
                    }.get(WAIT_S, TimeUnit.SECONDS)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "notes not ready: ${e.javaClass.simpleName}")
                book.recent(System.currentTimeMillis())
            }

        /** Deletes the notes in memory and the file. Runs after the lines still in the queue. */
        fun clear() {
            worker.execute {
                ensureLoaded()
                book.clear()
                tmp.delete()
                if (file.exists() && !file.delete()) android.util.Log.w(TAG, "notes file not deleted")
            }
        }

        /** Worker thread only: notes from before this start are read once. */
        private fun ensureLoaded() {
            if (loaded) return
            val earlier = book.recent(System.currentTimeMillis())
            try {
                if (file.exists()) book.load(file.readText(), System.currentTimeMillis())
            } catch (e: IOException) {
                // Not through Log: this class is the log sink's own store.
                android.util.Log.w(TAG, "notes not readable: ${e.javaClass.simpleName}")
            }
            earlier.forEach(book::add)
            loaded = true
        }

        /** Worker thread only. */
        private fun save() {
            saveSoon.set(false)
            try {
                dir.mkdirs()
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
            const val QUEUE = 500
            const val SAVE_EVERY_S = 15L
            const val WAIT_S = 3L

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
