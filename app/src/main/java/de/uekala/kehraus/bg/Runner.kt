package de.uekala.kehraus.bg

import android.content.Context
import de.uekala.kehraus.core.Analysis
import de.uekala.kehraus.core.DocCache
import de.uekala.kehraus.core.DocClassifier
import de.uekala.kehraus.core.DocSearch
import de.uekala.kehraus.core.DocTexts
import de.uekala.kehraus.core.DocVerdict
import de.uekala.kehraus.core.Documents
import de.uekala.kehraus.core.Growth
import de.uekala.kehraus.core.Journal
import de.uekala.kehraus.core.Move
import de.uekala.kehraus.core.Protection
import de.uekala.kehraus.core.RuleId
import de.uekala.kehraus.core.RunOptions
import de.uekala.kehraus.core.RunResult
import de.uekala.kehraus.core.Snapshot
import de.uekala.kehraus.core.SnapshotStore
import de.uekala.kehraus.data.Apps
import de.uekala.kehraus.data.Ocr
import de.uekala.kehraus.data.Prefs
import de.uekala.kehraus.data.Storage

object Runner {
    private fun options(ctx: Context, confirmed: Set<RuleId> = emptySet()) = RunOptions(
        // Der Papierkorb löscht nie von selbst.
        retentionDays = null,
        protection = Prefs.protection(ctx),
        confirmed = confirmed,
        removeEmptyDirs = Prefs.emptyDirs(ctx),
        sortJournal = if (Prefs.sortDownloads(ctx)) Storage.sortJournal(ctx) else null,
        screenshotJournal = if (Prefs.sortScreenshots(ctx)) Storage.screenshotJournal(ctx) else null,
    )

    /**
     * Der tägliche Lauf und „Jetzt sortieren": sortieren und Empfehlungen zählen. Verschiebt nichts in den
     * Papierkorb. [ocrBudgetMs] begrenzt, wie lange die Texterkennung in diesem Lauf Fotos prüfen darf.
     */
    fun run(ctx: Context, ocrBudgetMs: Long): RunResult? {
        if (!Storage.hasAccess()) return null
        val now = System.currentTimeMillis()
        val opts = options(ctx)
        var result = Storage.engine(ctx).run(Prefs.rules(ctx), opts, now)
        if (Prefs.sortDocs(ctx)) {
            val moved = runCatching { sortDocuments(ctx, now, opts.protection, ocrBudgetMs) }.getOrDefault(emptyList())
            if (moved.isNotEmpty()) {
                result = result.copy(
                    sorted = result.sorted + moved.size,
                    sortedDocuments = moved.size,
                    changedPaths = result.changedPaths + moved.flatMap { listOf(it.from, it.to) },
                )
            }
        }
        runCatching { recordSnapshot(ctx, now) }
        Prefs.recordRun(ctx, result)
        runCatching { Storage.history(ctx).record(result) }
        Storage.rescan(ctx, result.changedPaths)
        return result
    }

    /** Hält fest, wie voll Ordner und Apps heute sind – daraus entsteht „Neu dazugekommen“. */
    private fun recordSnapshot(ctx: Context, now: Long) {
        val report = Analysis.scan(Storage.root, Storage.trash().dir)
        val apps = if (Apps.hasUsageAccess(ctx)) Growth.apps(Apps.load(ctx)) else emptyList()
        SnapshotStore(Storage.snapshots(ctx)).add(Snapshot(now, Growth.folders(report), apps))
    }

    /** Prüft noch unbekannte Fotos per Texterkennung und legt erkannte Dokumente in den Dokumente-Ordner. */
    private fun sortDocuments(ctx: Context, now: Long, protection: Protection, budgetMs: Long): List<Move> {
        val cache = DocCache(Storage.docCache(ctx))
        val todo = Documents.candidates(Storage.root, now, cache.load(), protection)
        val deadline = System.currentTimeMillis() + budgetMs
        val batch = ArrayList<DocVerdict>()
        val texts = DocTexts(Storage.docTexts(ctx))
        var unreadable = 0
        for (f in todo) {
            if (System.currentTimeMillis() > deadline) break
            val text = Ocr.text(f)
            if (text == null) {
                // Nicht merken: Beim nächsten Lauf neu versuchen. Gehäufte Fehler heißen eher, dass die Erkennung klemmt.
                if (++unreadable >= 20) break
                continue
            }
            unreadable = 0
            val document = DocClassifier.isDocument(text)
            if (document) texts.add(mapOf(DocTexts.key(f) to text))
            batch += DocVerdict(f.absolutePath, f.lastModified(), document)
            if (batch.size >= 25) {
                cache.add(batch)
                batch.clear()
            }
        }
        cache.add(batch)
        val moved = Journal.apply(Documents.plan(Storage.root, now, cache.load(), protection), Storage.docJournal(ctx))
        // Belege, die vor der Suche einsortiert wurden oder von Hand dazukamen, nachträglich lesen.
        for (f in DocSearch.unread(Storage.root, texts.load())) {
            if (System.currentTimeMillis() > deadline) break
            texts.add(mapOf(DocTexts.key(f) to (Ocr.text(f) ?: continue)))
        }
        return moved
    }

    /**
     * Verschiebt die Treffer der genannten Regeln in den Papierkorb – nur nach Bestätigung durch den Nutzer.
     * Mit [only] (volle Pfade) nur die ausgewählten Treffer.
     */
    fun trash(ctx: Context, ids: Set<RuleId>, only: Set<String>? = null): RunResult? {
        if (!Storage.hasAccess() || ids.isEmpty()) return null
        val rules = Prefs.rules(ctx).filter { it.id in ids }
        val result = Storage.engine(ctx).trash(rules, options(ctx, confirmed = ids), System.currentTimeMillis(), only)
        runCatching { Storage.history(ctx).record(result) }
        Storage.rescan(ctx, result.changedPaths)
        return result
    }
}
