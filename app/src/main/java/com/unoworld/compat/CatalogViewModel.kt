package com.unoworld.compat

import android.app.Application
import android.util.AtomicFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable data class RevisionInfo(val revision:Long)
internal const val BUNDLED_REVISION = 36L
@Serializable data class CatalogResponse(val catalog: Catalog, val revision: Long = 0)
@Serializable data class Catalog(val categories: List<ModelCategory>)
@Serializable data class ModelCategory(val name: String, val brands: List<ModelBrand> = emptyList())
@Serializable data class ModelBrand(val name: String, val models: List<String> = emptyList()) {
    val count: Int get() = models.size - (if (models.lastOrNull() == SOON) 1 else 0)
}
@Serializable data class UpdateManifest(
    val versionName: String = "", val versionCode: Int = 0, val apkUrl: String = "",
    val releaseNotes: String = "", val minVersionCode: Int = 0, val sha256: String = "", val available: Boolean = false
)
data class SearchHit(val category: String, val brand: String, val model: String, val hay: String)
data class UiState(
    val catalog: Catalog? = null,
    val query: String = "", val hits: List<SearchHit> = emptyList(),
    val liveOnline: Boolean = false, val syncing: Boolean = false, val checkedAt: Long = 0,
    val updateAvailable: UpdateManifest? = null, val updateChecked: Boolean = false,
    val checkFailed: Boolean = false, val syncFailed: Boolean = false
)
private fun Catalog.cleaned(): Catalog {
    require(categories.isNotEmpty())
    return Catalog(categories.map { c ->
        ModelCategory(partName(c.name),c.brands.map { b -> ModelBrand(cleanName(b.name),cleanRows(b.models)) })
    })
}
private fun Catalog.index() = categories.flatMap { c ->
    c.brands.flatMap { b -> b.models.filter { it != SOON }.map { line ->
        SearchHit(c.name,b.name,line,norm(c.name+" "+b.name+" "+rowText(line)))
    } }
}
private data class Snapshot(val data: Catalog, val revision: Long, val rows: List<SearchHit> = data.index())

class CatalogViewModel(app: Application) : AndroidViewModel(app) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = AtomicFile(File(app.filesDir, "catalog-v36.json"))
    private val client = OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).callTimeout(25,TimeUnit.SECONDS).build()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state
    private var current: Snapshot? = null
    private var searching: Job? = null
    private var checking: Job? = null

    private var firstOpen: Job? = null
    private var firstOpenDone = false
    private var watcher: Job? = null
    private var refreshing = false

    fun startWatching() {
        if (watcher?.isActive == true) return
        checkUpdate()
        if (!firstOpenDone && firstOpen?.isActive != true) {
            firstOpen = viewModelScope.launch {
                for (wait in listOf(0L, 30_000L, 120_000L)) {
                    delay(wait)
                    firstOpenDone = withContext(Dispatchers.IO) {
                        runCatching { reportFirstOpen(getApplication(), client) }.getOrDefault(false)
                    }
                    if (firstOpenDone) break
                }
            }
        }
        watcher = viewModelScope.launch {
            checkCatalog(false)
            while (isActive) {
                delay(15_000)
                checkCatalog(true)
            }
        }
    }

    fun stopWatching() {
        firstOpen?.cancel()
        watcher?.cancel()
        watcher = null
    }

    private fun get(path: String): String = client.newCall(Request.Builder().url("https://rajmobile.shop/api/$path").build()).execute().use {
        check(it.isSuccessful)
        checkNotNull(it.body).string()
    }

    private fun parseResponse(text: String): Snapshot {
        val response = json.decodeFromString<CatalogResponse>(text)
        // The public site still served 14 categories at revision 12 before this release.
        require(response.revision > 12 || response.catalog.categories.any { it.name.contains("fingerprint",true) })
        return Snapshot(response.catalog.cleaned(),response.revision)
    }

    private fun display(snapshot: Snapshot, live: Boolean) {
        current = snapshot
        _state.update { it.copy(catalog=snapshot.data,liveOnline=live) }
        if (_state.value.query.isNotBlank()) updateQuery(_state.value.query, true)
    }

    fun refresh() = checkCatalog(false)

    private fun checkCatalog(silent: Boolean) {
        if (refreshing) return
        refreshing = true
        if (!silent) _state.update { it.copy(syncing=true,syncFailed=false) }
        viewModelScope.launch {
          try {
            if (current == null) {
                val first = withContext(Dispatchers.IO) {
                    runCatching { parseResponse(cache.readFully().decodeToString()) }.getOrNull()
                        ?.takeIf { it.revision >= BUNDLED_REVISION } ?: run {
                        val seed = getApplication<Application>().assets.open("catalog.json").bufferedReader().use { it.readText() }
                        Snapshot(json.decodeFromString<Catalog>(seed).cleaned(),BUNDLED_REVISION)
                    }
                }
                display(first,false)
            }
            val revision = current?.revision ?: 0
            val live = withContext(Dispatchers.IO) {
                runCatching {
                    val previous = current
                    if (previous != null && revision > 0) {
                        val info = json.decodeFromString<RevisionInfo>(get("catalog/revision"))
                        require(info.revision >= revision)
                        if (!needsCatalog(revision, info.revision)) return@runCatching previous
                    }
                    val raw = get("catalog")
                    val snap = parseResponse(raw)
                    require(snap.revision >= revision)
                    runCatching {
                        val stream = cache.startWrite()
                        try { stream.write(raw.encodeToByteArray()); cache.finishWrite(stream) }
                        catch(e: Exception) { cache.failWrite(stream); throw e }
                    }
                    snap
                }.getOrNull()
            }
            if (live != null && live !== current) display(live,true)
            _state.update { it.copy(syncing=false,liveOnline=live!=null,syncFailed=live==null,
                checkedAt=if(live!=null) System.currentTimeMillis() else it.checkedAt) }
          } finally {
              refreshing = false
          }
        }
    }

    fun checkUpdate() {
        if (checking?.isActive == true) return
        _state.update { it.copy(updateChecked=false,checkFailed=false) }
        checking = viewModelScope.launch {
            val manifest = withContext(Dispatchers.IO) {
                runCatching { json.decodeFromString<UpdateManifest>(get("app/latest-manifest")) }.getOrNull()
            }
            val valid = manifest?.takeIf { it.available && it.versionCode > 0 && it.apkUrl == RELEASE_URL && it.versionName.isNotBlank() }
            val next = valid?.takeIf { it.versionCode > BuildConfig.VERSION_CODE && !BuildConfig.DEBUG }
            _state.update { it.copy(updateChecked=true,checkFailed=valid==null,updateAvailable=next) }
        }
    }

    fun updateQuery(q: String) = updateQuery(q, false)

    private fun updateQuery(q: String, keep: Boolean) {
        searching?.cancel()
        _state.update { it.copy(query=q,hits=if(keep) it.hits else emptyList()) }
        val tokens = words(q)
        val rows = current?.rows ?: return
        if (tokens.isEmpty()) return
        searching = viewModelScope.launch {
            val results = withContext(Dispatchers.Default) {
                rows.mapNotNull { row ->
                    val rank = score(row.hay,tokens)
                    if (rank < 0) null else row to rank
                }.sortedWith(compareBy({ it.second },{ if (it.first.category.contains("FOLDER",true)) 0 else 1 },{ it.first.model.length }))
                 .map { it.first }
            }
            _state.update { it.copy(hits=results) }
        }
    }
}
