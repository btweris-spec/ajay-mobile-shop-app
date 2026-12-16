package com.unoworld.compat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable data class CatalogResponse(val catalog: Catalog? = null)
@Serializable data class Catalog(val categories: List<ModelCategory> = emptyList())
@Serializable data class ModelCategory(val name: String, val brands: List<ModelBrand> = emptyList())
@Serializable data class ModelBrand(val name: String, val models: List<String> = emptyList())
@Serializable data class UpdateManifest(val versionName: String = "", val versionCode: Int = 0, val apkUrl: String = "")
data class SearchHit(val category: String, val brand: String, val model: String)
data class UiState(
    val catalog: Catalog? = null,
    val query: String = "",
    val hits: List<SearchHit> = emptyList(),
    val liveOnline: Boolean = false,
    val updateAvailable: UpdateManifest? = null
)

class CatalogViewModel(app: Application) : AndroidViewModel(app) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cache = File(app.filesDir, "catalog_cache.json")
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    init { refresh(); checkUpdate() }

    fun refresh() {
        viewModelScope.launch {
            val local = runCatching { json.decodeFromString<CatalogResponse>(cache.readText()).catalog }.getOrNull()
            if (local != null) _state.value = _state.value.copy(catalog = local)
            val live = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url("https://rajmobile.shop/api/catalog").build()
                    client.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) return@use null
                        val parsed = json.decodeFromString<CatalogResponse>(r.body!!.string())
                        cache.writeText(json.encodeToString(parsed))
                        parsed.catalog
                    }
                }.getOrNull()
            }
            _state.value = _state.value.copy(catalog = live ?: local ?: _state.value.catalog, liveOnline = live != null)
        }
    }

    fun checkUpdate() {
        viewModelScope.launch {
            val manifest = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url("https://rajmobile.shop/api/app/latest-manifest").build()
                    client.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) return@use null
                        json.decodeFromString<UpdateManifest>(r.body!!.string())
                    }
                }.getOrNull()
            }
            if (manifest != null && manifest.versionCode > BuildConfig.VERSION_CODE) {
                _state.value = _state.value.copy(updateAvailable = manifest)
            }
        }
    }

    fun updateQuery(q: String) { _state.value = _state.value.copy(query = q, hits = search(q)) }
    fun selectHub(key: String) { _state.value = _state.value.copy(query = key, hits = search(key)) }

    private fun search(q: String): List<SearchHit> {
        val cat = _state.value.catalog ?: return emptyList()
        val ql = q.lowercase().trim()
        if (ql.isEmpty()) return emptyList()
        val terms = ql.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val scored = mutableListOf<Pair<Int, SearchHit>>()
        for (c in cat.categories) for (b in c.brands) for (m in b.models) {
            val ml = m.lowercase().trim()
            val score = when {
                ml == ql -> 0
                ml.startsWith(ql) -> 1
                ml.contains(ql) -> 2
                else -> {
                    val hay = "${c.name} ${b.name} $m".lowercase()
                    if (terms.all { hay.contains(it) }) 3 else -1
                }
            }
            if (score >= 0) scored.add(score to SearchHit(c.name, b.name, m))
        }
        return scored.sortedBy { it.first }.map { it.second }.take(200)
    }
}
