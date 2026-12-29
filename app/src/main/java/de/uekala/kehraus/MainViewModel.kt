package de.uekala.kehraus

import android.app.Application
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.uekala.kehraus.bg.CleanWorker
import de.uekala.kehraus.bg.Runner
import de.uekala.kehraus.core.Analysis
import de.uekala.kehraus.core.AppUsage
import de.uekala.kehraus.core.DocCache
import de.uekala.kehraus.core.Documents
import de.uekala.kehraus.core.DownloadSorter
import de.uekala.kehraus.core.Journal
import de.uekala.kehraus.core.Keeper
import de.uekala.kehraus.core.ScreenshotSorter
import de.uekala.kehraus.core.DupGroup
import de.uekala.kehraus.core.Duplicates
import de.uekala.kehraus.core.HistoryEntry
import de.uekala.kehraus.core.Orphan
import de.uekala.kehraus.core.Orphans
import de.uekala.kehraus.core.Blur
import de.uekala.kehraus.core.Doc
import de.uekala.kehraus.core.DocSearch
import de.uekala.kehraus.core.DocTexts
import de.uekala.kehraus.core.FileInfo
import de.uekala.kehraus.core.Growth
import de.uekala.kehraus.core.GrowthReport
import de.uekala.kehraus.core.Hit
import de.uekala.kehraus.core.Review
import de.uekala.kehraus.core.ReviewMonth
import de.uekala.kehraus.core.ReviewedStore
import de.uekala.kehraus.core.SharpScore
import de.uekala.kehraus.core.Shrink
import de.uekala.kehraus.core.ShrinkPlan
import de.uekala.kehraus.core.SnapshotStore
import de.uekala.kehraus.core.Protection
import de.uekala.kehraus.core.Report
import de.uekala.kehraus.core.RuleConfig
import de.uekala.kehraus.core.RuleId
import de.uekala.kehraus.core.Motifs
import de.uekala.kehraus.core.Similar
import de.uekala.kehraus.core.SimilarGroup
import de.uekala.kehraus.core.TrashEntry
import de.uekala.kehraus.data.Apps
import de.uekala.kehraus.data.LastRun
import de.uekala.kehraus.data.Opener
import de.uekala.kehraus.data.Prefs
import de.uekala.kehraus.data.Motive
import de.uekala.kehraus.data.Prints
import de.uekala.kehraus.data.Sharpness
import de.uekala.kehraus.data.Shrinker
import de.uekala.kehraus.data.Storage
import de.uekala.kehraus.data.StorageInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Was eine Regel im Moment treffen würde, größte Dateien zuerst. */
data class Preview(val count: Int, val bytes: Long, val hits: List<Hit>)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()

    var hasAccess by mutableStateOf(Storage.hasAccess()); private set
    var rules by mutableStateOf(Prefs.rules(app)); private set
    var previews by mutableStateOf<Map<RuleId, Preview>>(emptyMap()); private set
    var trash by mutableStateOf<List<TrashEntry>>(emptyList()); private set
    var history by mutableStateOf<List<HistoryEntry>>(emptyList()); private set
    var storage by mutableStateOf<StorageInfo?>(null); private set
    var protection by mutableStateOf(Prefs.protection(app)); private set
    var auto by mutableStateOf(Prefs.auto(app)); private set
    var notify by mutableStateOf(Prefs.notify(app)); private set
    var emptyDirs by mutableStateOf(Prefs.emptyDirs(app)); private set
    var sortDownloads by mutableStateOf(Prefs.sortDownloads(app)); private set

    /** Wie viele Downloads im Moment einsortiert würden und wie viele sich zurücklegen lassen. */
    var sortPreview by mutableStateOf(0); private set
    var sortPending by mutableStateOf(0); private set

    var sortScreenshots by mutableStateOf(Prefs.sortScreenshots(app)); private set
    var screenshotPreview by mutableStateOf(0); private set
    var screenshotPending by mutableStateOf(0); private set

    var sortDocs by mutableStateOf(Prefs.sortDocs(app)); private set

    /** Texterkennung: geprüfte Fotos, noch offene, gefundene Dokumente am alten Platz, einsortierte zum Zurücknehmen. */
    var docChecked by mutableStateOf(0); private set
    var docOpen by mutableStateOf(0); private set
    var docFound by mutableStateOf(0); private set
    var docPending by mutableStateOf(0); private set
    var lastRun by mutableStateOf<LastRun?>(Prefs.lastRun(app)); private set
    var totalFreed by mutableStateOf(Prefs.totalFreed(app)); private set

    /** Ergebnis der letzten Speicher-Analyse; null, solange noch keine gelaufen ist. */
    var report by mutableStateOf<Report?>(null); private set
    var duplicates by mutableStateOf<List<DupGroup>?>(null); private set

    /** Gruppen ähnlicher Fotos; null, solange noch nicht gesucht wurde. Die Suche startet man eigens. */
    var similar by mutableStateOf<List<SimilarGroup>?>(null); private set

    /** Gruppen von Fotos mit gleichem Motiv; null, solange die Suche nicht so weit gekommen ist. */
    var motifs by mutableStateOf<List<SimilarGroup>?>(null); private set

    /** Fortschrittstext, solange die Suche nach ähnlichen Fotos läuft. */
    var similarProgress by mutableStateOf<String?>(null); private set
    private var similarJob: Job? = null

    /** Ordner unter Android/media, deren App nicht mehr installiert ist. */
    var orphans by mutableStateOf<List<Orphan>>(emptyList()); private set

    /** Fortschrittstext, solange die Analyse läuft. */
    var analyzing by mutableStateOf<String?>(null); private set

    /** Pfade, die seit der Analyse in den Papierkorb gewandert sind – die Listen blenden sie aus. */
    var gone by mutableStateOf<Set<String>>(emptySet()); private set

    /** Was seit etwa einer Woche gewachsen ist; null, solange es keine zwei Stände gibt. */
    var growth by mutableStateOf<GrowthReport?>(null); private set

    /** Einsortierte Belege mit Text und die Pfade, die sich zurücklegen lassen. */
    var docs by mutableStateOf<List<Doc>>(emptyList()); private set
    var docsUndoable by mutableStateOf<Set<String>>(emptySet()); private set

    /** Kamerafotos je Monat zum Durchsehen. */
    var months by mutableStateOf<List<ReviewMonth>>(emptyList()); private set

    /** Schärfe der Kamerafotos; null, solange noch nicht gemessen wurde. */
    var sharpness by mutableStateOf<List<SharpScore>?>(null); private set
    var sharpProgress by mutableStateOf<String?>(null); private set
    private var sharpJob: Job? = null

    /** Videos, bei denen sich Verkleinern lohnt; null, solange noch nicht geprüft wurde. */
    var shrinkPlans by mutableStateOf<List<ShrinkPlan>?>(null); private set
    var checkingVideos by mutableStateOf(false); private set

    /** Pfad des Videos, das gerade verkleinert wird, und der Fortschritt in Prozent. */
    var shrinking by mutableStateOf<String?>(null); private set
    var shrinkPercent by mutableStateOf(0); private set
    private var shrinkJob: Job? = null

    var usageAccess by mutableStateOf(Apps.hasUsageAccess(app)); private set

    /** Installierte Apps mit Größe und letzter Nutzung; null, solange noch nicht ausgelesen. */
    var apps by mutableStateOf<List<AppUsage>?>(null); private set
    var loadingApps by mutableStateOf(false); private set

    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)

    /** Was die letzte Aktion in den Papierkorb gelegt hat – für „Rückgängig“ in der Meldung. */
    var undoIds by mutableStateOf<List<String>>(emptyList()); private set

    val trashBytes: Long get() = trash.sumOf { it.size }

    fun refresh() {
        hasAccess = Storage.hasAccess()
        lastRun = Prefs.lastRun(ctx)
        totalFreed = Prefs.totalFreed(ctx)
        history = runCatching { Storage.history(ctx).entries().take(30) }.getOrDefault(emptyList())
        // Nach der Rückkehr aus den Systemeinstellungen (Zugriff erteilt, Cache geleert, App entfernt) neu auslesen.
        usageAccess = Apps.hasUsageAccess(ctx)
        if (usageAccess) loadApps()
        if (!hasAccess) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val current = rules
            val guard = protection
            val (plan, pending) = withContext(Dispatchers.IO) {
                runCatching {
                    Journal.open(DownloadSorter.plan(Storage.root, now, protection = guard), Storage.sortJournal(ctx)).size to DownloadSorter.pending(Storage.sortJournal(ctx))
                }.getOrDefault(0 to 0)
            }
            sortPreview = plan
            sortPending = pending
            withContext(Dispatchers.IO) {
                runCatching {
                    val shots = Journal.open(ScreenshotSorter.plan(Storage.root, now, guard), Storage.screenshotJournal(ctx)).size
                    val shotsPending = Journal.pending(Storage.screenshotJournal(ctx))
                    val cache = DocCache(Storage.docCache(ctx)).load()
                    listOf(
                        shots, shotsPending, cache.size,
                        Documents.candidates(Storage.root, now, cache, guard).size,
                        Journal.open(Documents.plan(Storage.root, now, cache, guard), Storage.docJournal(ctx)).size,
                        Journal.pending(Storage.docJournal(ctx)),
                    )
                }.getOrNull()
            }?.let { v ->
                screenshotPreview = v[0]
                screenshotPending = v[1]
                docChecked = v[2]
                docOpen = v[3]
                docFound = v[4]
                docPending = v[5]
            }
            val (t, s, p) = withContext(Dispatchers.IO) {
                Triple(
                    runCatching { Storage.trash().entries() }.getOrDefault(emptyList()),
                    Storage.info(),
                    current.associate { it.id to preview(it, now, guard) },
                )
            }
            trash = t
            storage = s
            previews = p
            withContext(Dispatchers.IO) {
                growth = runCatching { Growth.compare(SnapshotStore(Storage.snapshots(ctx)).load()) }.getOrNull()
                docs = runCatching { DocSearch.docs(Storage.root, DocTexts(Storage.docTexts(ctx)).load()) }.getOrDefault(emptyList())
                docsUndoable = runCatching { Journal.targets(Storage.docJournal(ctx)) }.getOrDefault(emptySet())
                months = runCatching { Review.months(Storage.root, ReviewedStore(Storage.reviewed(ctx)).load(), guard) }.getOrDefault(emptyList())
            }
        }
    }

    private fun preview(rule: RuleConfig, now: Long, guard: Protection): Preview {
        // Der Inhaltsvergleich liest viele Dateien ganz. Solange die Regel aus ist, läuft er nur im Reiter Analyse.
        if (rule.id == RuleId.DUPLICATES && !rule.enabled) return Preview(-1, 0, emptyList())
        val hits = runCatching { Storage.engine(ctx).preview(rule, now, guard) }.getOrDefault(emptyList())
        return Preview(hits.size, hits.sumOf { it.size }, hits.sortedByDescending { it.size })
    }

    fun setRule(c: RuleConfig) {
        Prefs.setRule(ctx, c)
        rules = Prefs.rules(ctx)
        if (!hasAccess) return
        val guard = protection
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) { preview(c, System.currentTimeMillis(), guard) }
            previews = previews + (c.id to p)
        }
    }

    /** Sortiert (wenn eingeschaltet) und zählt die Empfehlungen neu. Verschiebt nichts in den Papierkorb. */
    fun runNow() {
        if (busy) return
        busy = true
        viewModelScope.launch {
            // Von Hand: höchstens eine Minute Texterkennung je Tipp, damit die App nicht ewig „läuft“.
            val result = withContext(Dispatchers.IO) { runCatching { Runner.run(ctx, ocrBudgetMs = 60_000L) } }
            busy = false
            val r = result.getOrNull()
            message = when {
                result.isFailure -> klartext(result.exceptionOrNull())
                r == null -> "Erst den Dateizugriff erlauben"
                r.sorted == 0 && r.emptyDirs == 0 -> "Nichts zu sortieren"
                else -> buildString {
                    if (r.sorted > 0) append("${files(r.sorted)} einsortiert")
                    if (r.emptyDirs > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${r.emptyDirs} leere Ordner entfernt")
                    }
                }
            }
            refresh()
        }
    }

    /** Verschiebt, was eine Regel gerade findet, in den Papierkorb. Nur nach Bestätigung in der Oberfläche aufrufen. */
    fun trashRule(id: RuleId) = trashHits(id, null)

    /** Wie [trashRule], aber nur die ausgewählten Dateien (volle Pfade); null = alle Treffer. */
    fun trashHits(id: RuleId, paths: Set<String>?) = trashAction(undoable = true) {
        val r = Runner.trash(ctx, setOf(id), paths) ?: return@trashAction "Erst den Dateizugriff erlauben"
        gone = gone + r.changedPaths
        buildString {
            append("${files(r.moved)} (${size(r.movedBytes)}) in den Papierkorb verschoben")
            if (r.failed > 0) append(" · ${files(r.failed)} ließen sich nicht verschieben")
        }
    }

    /** Alle Empfehlungen der Übersicht auf einmal – mit Rückgängig. Nur nach Bestätigung aufrufen. */
    fun trashRecommended(ids: Set<RuleId>) = trashAction(undoable = true) {
        if (ids.isEmpty()) return@trashAction "Nichts zu verschieben"
        val r = Runner.trash(ctx, ids) ?: return@trashAction "Erst den Dateizugriff erlauben"
        gone = gone + r.changedPaths
        buildString {
            append("${files(r.moved)} (${size(r.movedBytes)}) in den Papierkorb verschoben")
            if (r.failed > 0) append(" · ${files(r.failed)} ließen sich nicht verschieben")
        }
    }

    fun restore(ids: List<String>, protect: Boolean = false) = trashAction {
        val store = Storage.trash()
        val restored = ids.mapNotNull { store.restore(it) }
        Storage.rescan(ctx, restored.map { it.absolutePath })
        gone = gone - restored.map { it.absolutePath }.toSet()
        if (protect && restored.isNotEmpty()) {
            saveProtection(protection.copy(files = protection.files + restored.map { it.absolutePath }))
        }
        when {
            restored.size != ids.size -> "${restored.size} von ${ids.size} wiederhergestellt"
            protect -> "Zurückgelegt und geschützt"
            else -> "${files(restored.size)} zurückgelegt"
        }
    }

    fun delete(ids: List<String>) = trashAction {
        val freed = Storage.trash().delete(ids)
        Prefs.addFreed(ctx, freed.bytes)
        "${files(freed.count)} endgültig gelöscht (${size(freed.bytes)})"
    }

    private fun trashAction(undoable: Boolean = false, block: () -> String) {
        if (busy) return
        busy = true
        undoIds = emptyList()
        viewModelScope.launch {
            var added = emptyList<String>()
            val text = withContext(Dispatchers.IO) {
                val before = if (undoable) runCatching { Storage.trash().entries().map { it.id }.toSet() }.getOrDefault(emptySet()) else emptySet()
                val t = runCatching(block).getOrElse { klartext(it) }
                if (undoable) {
                    added = runCatching { Storage.trash().entries().map { it.id }.filter { it !in before } }.getOrDefault(emptyList())
                }
                t
            }
            busy = false
            undoIds = added
            message = text
            refresh()
        }
    }

    /** Legt zurück, was die letzte Aktion verschoben hat. */
    fun undoLast() {
        val ids = undoIds
        if (ids.isEmpty()) return
        undoIds = emptyList()
        gone = gone - ids.mapNotNull { id -> trash.firstOrNull { it.id == id }?.original }.toSet()
        restore(ids)
    }

    // ---------- Apps ----------

    fun loadApps() {
        usageAccess = Apps.hasUsageAccess(ctx)
        if (!usageAccess || loadingApps) return
        loadingApps = true
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { runCatching { Apps.load(ctx) } }
            loadingApps = false
            if (list.isSuccess) apps = list.getOrNull() else message = "Apps ließen sich nicht auslesen – bitte den Nutzungszugriff prüfen und neu öffnen"
        }
    }

    // ---------- Analyse ----------

    fun analyze() {
        if (analyzing != null || !hasAccess) return
        analyzing = "Speicher wird durchsucht …"
        val guard = protection
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { Analysis.scan(Storage.root, Storage.trash().dir) }.getOrNull()
            }
            similarJob?.cancel()
            similar = null
            motifs = null
            sharpJob?.cancel()
            sharpness = null
            shrinkPlans = null
            gone = emptySet()
            report = r
            duplicates = null
            orphans = if (r == null) emptyList() else withContext(Dispatchers.IO) {
                runCatching { Orphans.find(r, Apps.installed(ctx)) }.getOrDefault(emptyList())
            }
            if (r == null) {
                message = "Analyse nicht möglich – bitte den Dateizugriff prüfen und noch einmal starten"
            } else {
                analyzing = "Duplikate werden gesucht …"
                duplicates = withContext(Dispatchers.IO) {
                    runCatching {
                        Duplicates.find(r.files, r.root, guard, cache = Storage.hashCache(ctx)) { done, total ->
                            analyzing = "Duplikate werden gesucht … $done von $total"
                        }
                    }.getOrDefault(emptyList())
                }
            }
            analyzing = null
        }
    }

    /**
     * Sucht in den Fotos der letzten Analyse nach Serienbildern und fast gleichen Bildern, danach mit dem
     * Bildmodell nach Fotos mit gleichem Motiv. Beim ersten Mal wird jedes Foto zweimal gelesen; das dauert und
     * lässt sich mit [cancelSimilar] abbrechen – Gelesenes bleibt gemerkt.
     */
    fun findSimilar() {
        val r = report ?: return
        if (similarJob?.isActive == true) return
        val guard = protection
        // Exakte Kopien stehen schon bei den Duplikaten, Verschobenes liegt im Papierkorb.
        val skip = duplicates.orEmpty().flatMap { it.copies }.map { it.path }.toSet() + gone
        similarProgress = "Fotos werden gelesen …"
        similarJob = viewModelScope.launch {
            val self = coroutineContext[Job]
            try {
                motifs = null
                val prints = withContext(Dispatchers.IO) {
                    val photos = Similar.candidates(r.files, r.root).filter { it.path !in skip }
                    val prints = Prints.load(ctx, photos) { done, total ->
                        similarProgress = "Fotos werden gelesen … $done von $total"
                    }
                    similarProgress = "Fotos werden verglichen …"
                    similar = Similar.find(prints, r.root, guard)
                    prints
                }
                // Zweiter Schritt: gleiches Motiv. Was schon bei den ähnlichen Fotos weg kann, bleibt außen vor.
                val taken = similar.orEmpty().flatMap { it.others }.map { it.path }.toSet()
                similarProgress = "Motive werden erkannt …"
                motifs = withContext(Dispatchers.IO) {
                    try {
                        val vectors = Motive.load(ctx, prints.filter { it.path !in taken }) { done, total ->
                            similarProgress = "Motive werden erkannt … $done von $total"
                        }
                        Motifs.find(vectors, prints, r.root, guard, taken)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = "Das Bildmodell ließ sich nicht starten – gleiche Motive werden diesmal nicht gesucht"
                        emptyList()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Suche nach ähnlichen Fotos abgebrochen – bitte noch einmal starten"
            } finally {
                // Läuft inzwischen eine neue Suche, gehört der Fortschrittstext ihr.
                if (similarJob === self || similarJob?.isActive != true) similarProgress = null
            }
        }
    }

    fun cancelSimilar() {
        similarJob?.cancel()
    }

    /** Misst, wie scharf die Kamerafotos der letzten Analyse sind. Die Schwelle wählt die Oberfläche. */
    fun findBlurry() {
        val r = report ?: return
        if (sharpJob?.isActive == true) return
        sharpProgress = "Fotos werden gelesen …"
        sharpJob = viewModelScope.launch {
            try {
                sharpness = withContext(Dispatchers.IO) {
                    Sharpness.load(ctx, Blur.candidates(r.files, r.root).filter { it.path !in gone }) { done, total ->
                        sharpProgress = "Fotos werden gelesen … $done von $total"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Suche nach unscharfen Fotos abgebrochen – bitte noch einmal starten"
            } finally {
                sharpProgress = null
            }
        }
    }

    fun cancelBlurry() {
        sharpJob?.cancel()
    }

    // ---------- Videos verkleinern ----------

    fun checkVideos() {
        val r = report ?: return
        if (checkingVideos) return
        checkingVideos = true
        val guard = protection
        viewModelScope.launch {
            shrinkPlans = withContext(Dispatchers.IO) {
                Shrink.candidates(r.files, r.root, guard).filter { it.path !in gone }
                    .mapNotNull { f -> Shrinker.info(f)?.let(Shrink::plan) }
                    .sortedByDescending { it.saves }
            }
            checkingVideos = false
        }
    }

    /**
     * Rechnet ein Video kleiner. Erst wenn die neue Fassung vollständig ist, wandert das Original in den
     * Papierkorb; bei Fehlern und beim Abbrechen bleibt es unberührt.
     */
    fun shrink(plan: ShrinkPlan) {
        if (shrinking != null) return
        shrinking = plan.video.path
        shrinkPercent = 0
        shrinkJob = viewModelScope.launch {
            val dir = Storage.workDir
            val out = File(dir, "video.mp4")
            try {
                val free = withContext(Dispatchers.IO) {
                    dir.mkdirs()
                    out.delete()
                    Storage.info()?.free ?: 0
                }
                if (free < plan.estimate * 3 / 2) {
                    message = "Zu wenig freier Speicher – bitte zuerst den Papierkorb leeren"
                    return@launch
                }
                Shrinker.export(ctx, plan, out) { shrinkPercent = it }
                message = withContext(Dispatchers.IO) { finishShrink(plan, out) }
                shrinkPlans = shrinkPlans?.filter { it.video.path != plan.video.path }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Dieses Video ließ sich nicht verkleinern. Das Original ist unverändert."
            } finally {
                out.delete()
                shrinking = null
            }
        }
    }

    private fun finishShrink(plan: ShrinkPlan, out: File): String {
        val original = File(plan.video.path)
        val made = Shrinker.info(FileInfo(out.path, out.length(), out.lastModified()))
        val changed = original.length() != plan.video.size || original.lastModified() != plan.video.modified
        if (made == null || changed || !Shrink.good(plan.video, made.durationMs, out.length()) || Shrinker.hasAudio(original) != Shrinker.hasAudio(out)) {
            return "Das Ergebnis war unvollständig oder kaum kleiner. Das Original ist unverändert."
        }
        val small = out.length()
        val target = Shrink.swap(Storage.trash(), original, out, SHRUNK, System.currentTimeMillis())
            ?: return "Das Video ließ sich nicht ersetzen. Das Original ist unverändert."
        Storage.rescan(ctx, listOf(original.absolutePath, target.absolutePath))
        return "Von ${size(plan.video.size)} auf ${size(small)} verkleinert. Das Original liegt im Papierkorb."
    }

    fun cancelShrink() {
        shrinkJob?.cancel()
    }

    // ---------- Durchsehen und Belege ----------

    /** Schließt eine Durchsicht ab: [keep] kommt nicht wieder, [away] wandert in den Papierkorb. */
    fun finishReview(keep: List<Hit>, away: List<Hit>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { ReviewedStore(Storage.reviewed(ctx)).add(keep) } }
            if (away.isEmpty()) refresh() else trashFiles(away.map { it.file.absolutePath }, REVIEW)
        }
    }

    /** Legt einen falsch erkannten Beleg zurück; die Sortierung lässt ihn danach liegen. */
    fun notADoc(path: String) = trashAction {
        val undone = Journal.undo(Storage.docJournal(ctx), setOf(path))
        Storage.rescan(ctx, undone.flatMap { listOf(it.from, it.to) })
        if (undone.isEmpty()) "Ließ sich nicht zurücklegen – am alten Platz liegt schon etwas" else "An den alten Platz zurückgelegt"
    }

    /** Verschiebt einzelne Dateien von Hand in den Papierkorb; [label] steht später als Herkunft dabei. */
    fun trashFiles(paths: List<String>, label: String) = trashAction(undoable = true) {
        val store = Storage.trash()
        val now = System.currentTimeMillis()
        var bytes = 0L
        val moved = paths.filter { path ->
            val entry = store.add(File(path), label, now)
            if (entry != null) bytes += entry.size
            entry != null
        }
        Storage.rescan(ctx, moved)
        gone = gone + moved
        if (moved.size == paths.size) "${files(moved.size)} (${size(bytes)}) in den Papierkorb verschoben"
        else "${moved.size} von ${paths.size} verschoben"
    }

    /**
     * Verschiebt die Kopien der [groups] in den Papierkorb. Jede wird vorher frisch mit dem Original verglichen;
     * fehlt das Original inzwischen oder ist der Inhalt anders, bleibt die Kopie liegen.
     */
    fun trashCopies(groups: List<DupGroup>) = trashAction(undoable = true) {
        val store = Storage.trash()
        val now = System.currentTimeMillis()
        val moved = ArrayList<String>()
        var bytes = 0L
        for (g in groups) {
            for (c in Duplicates.confirmed(g, protection)) {
                val entry = store.add(File(c.path), DUPLICATE, now) ?: continue
                moved += c.path
                bytes += entry.size
            }
        }
        Storage.rescan(ctx, moved)
        gone = gone + moved
        val left = groups.sumOf { it.copies.size } - moved.size
        buildString {
            append("${files(moved.size)} (${size(bytes)}) in den Papierkorb verschoben")
            if (left > 0) append(" · ${files(left)} übersprungen – bitte die Analyse neu starten")
        }
    }

    /** Legt den ganzen Ordner einer nicht mehr installierten App in den Papierkorb. */
    fun trashOrphan(orphan: Orphan) {
        val r = report ?: return
        trashFiles(Orphans.filesOf(r, orphan).map { it.path }, ORPHAN)
    }

    // ---------- Schutzliste ----------

    private fun saveProtection(p: Protection) {
        Prefs.setProtection(ctx, p)
        protection = p
    }

    fun protectFolder(path: String) {
        saveProtection(protection.copy(folders = protection.folders + path))
        refresh()
    }

    fun protectFile(path: String) = protectFiles(setOf(path))

    fun protectFiles(paths: Set<String>) {
        saveProtection(protection.copy(files = protection.files + paths))
        refresh()
    }

    fun unprotect(path: String) {
        saveProtection(Protection(protection.folders - path, protection.files - path))
        refresh()
    }

    // ---------- Einstellungen ----------

    fun updateAuto(v: Boolean) {
        auto = v
        Prefs.setAuto(ctx, v)
        CleanWorker.sync(ctx)
    }

    fun updateNotify(v: Boolean) {
        notify = v
        Prefs.setNotify(ctx, v)
    }

    fun updateSortDownloads(v: Boolean) {
        sortDownloads = v
        Prefs.setSortDownloads(ctx, v)
        if (v) sortAgain(Storage.sortJournal(ctx))
    }

    /** Wer eine Sortierung neu einschaltet, will auch einsortieren, was er früher zurückgelegt hat. */
    private fun sortAgain(journal: File) {
        Journal.forgetKept(journal)
        refresh()
    }

    /** Legt alle einsortierten Downloads zurück an ihren alten Platz. */
    fun undoSort() = trashAction {
        val undone = DownloadSorter.undo(Storage.sortJournal(ctx))
        Storage.rescan(ctx, undone.flatMap { listOf(it.from, it.to) })
        "${files(undone.size)} zurück in den Download-Ordner gelegt" + blocked(Storage.sortJournal(ctx))
    }

    fun updateSortScreenshots(v: Boolean) {
        sortScreenshots = v
        Prefs.setSortScreenshots(ctx, v)
        if (v) sortAgain(Storage.screenshotJournal(ctx))
    }

    fun undoScreenshots() = trashAction {
        val undone = Journal.undo(Storage.screenshotJournal(ctx))
        Storage.rescan(ctx, undone.flatMap { listOf(it.from, it.to) })
        "${files(undone.size)} zurück nach Screenshots gelegt" + blocked(Storage.screenshotJournal(ctx))
    }

    fun updateSortDocs(v: Boolean) {
        sortDocs = v
        Prefs.setSortDocs(ctx, v)
        if (v) sortAgain(Storage.docJournal(ctx))
    }

    fun undoDocs() = trashAction {
        val undone = Journal.undo(Storage.docJournal(ctx))
        Storage.rescan(ctx, undone.flatMap { listOf(it.from, it.to) })
        "${files(undone.size)} an ihren alten Platz zurückgelegt" + blocked(Storage.docJournal(ctx))
    }

    /** Zusatz zur Meldung, wenn beim Zurücknehmen etwas liegen geblieben ist. */
    private fun blocked(journal: File): String {
        val left = Journal.pending(journal)
        return if (left == 0) "" else " · ${files(left)} nicht, am alten Platz liegt schon etwas"
    }

    /** Legt WhatsApp-Bilder ins Album „WhatsApp behalten“, damit keine Regel sie mehr empfiehlt. */
    fun keepFiles(paths: Set<String>) = trashAction {
        val kept = paths.mapNotNull { path -> Keeper.keep(Storage.root, File(path))?.let { path to it.absolutePath } }
        Storage.rescan(ctx, kept.flatMap { listOf(it.first, it.second) })
        gone = gone + kept.map { it.first }
        if (kept.size == paths.size) "${files(kept.size)} nach „WhatsApp behalten“ gelegt"
        else "${kept.size} von ${paths.size} nach „WhatsApp behalten“ gelegt"
    }

    /** Öffnet eine Datei in der passenden App. [name] ist der ursprüngliche Name, falls sie im Papierkorb liegt. */
    fun open(file: File, name: String = file.name) {
        if (!Opener.open(ctx, file, name)) message = "Keine App gefunden, die diese Datei öffnen kann"
    }

    fun updateEmptyDirs(v: Boolean) {
        emptyDirs = v
        Prefs.setEmptyDirs(ctx, v)
    }

    fun size(bytes: Long): String = Formatter.formatShortFileSize(ctx, bytes)

    companion object {
        fun files(n: Int): String = if (n == 1) "1 Datei" else "$n Dateien"

        /** Herkunft im Papierkorb für Dateien, die keine Regel verschoben hat. */
        const val MANUAL = "MANUAL"
        const val DUPLICATE = "DUPLICATES"
        const val SIMILAR = "SIMILAR"
        const val MOTIF = "MOTIF"
        const val ORPHAN = "ORPHAN"
        const val REVIEW = "REVIEW"
        const val BLURRY = "BLURRY"
        const val SHRUNK = "SHRUNK"
    }

    /** Sagt ohne Systemtext, was schiefging und was hilft. */
    private fun klartext(e: Throwable?): String = when (e) {
        is SecurityException -> "Kein Zugriff – bitte den Dateizugriff erneut erlauben"
        is java.io.IOException -> "Dateien ließen sich nicht verschieben – ist der Speicher voll?"
        is OutOfMemoryError -> "Zu wenig Arbeitsspeicher – bitte andere Apps schließen und noch einmal versuchen"
        else -> "Das hat nicht geklappt – bitte noch einmal versuchen"
    }
}
