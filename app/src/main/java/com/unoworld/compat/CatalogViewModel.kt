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
@Serializable data class UpdateManifest(
    val versionName: String = "",
    val versionCode: Int = 0,
    val apkUrl: String = "",
    val releaseNotes: String = "",
    val minVersionCode: Int = 0,
    val sha256: String = "",
    val available: Boolean = false
)
data class SearchHit(val category: String, val brand: String, val model: String, val score: Int = 0, val priority: Int = 2)
data class UiState(
    val catalog: Catalog? = null,
    val query: String = "",
    val hits: List<SearchHit> = emptyList(),
    val liveOnline: Boolean = false,
    val updateAvailable: UpdateManifest? = null,
    val updateChecked: Boolean = false
)

class CatalogViewModel(app: Application) : AndroidViewModel(app) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cache = File(app.filesDir, "catalog_cache.json")
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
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
            _state.value = _state.value.copy(
                catalog = live ?: local ?: _state.value.catalog,
                liveOnline = live != null
            )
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
            if (manifest != null && manifest.available && manifest.versionCode > BuildConfig.VERSION_CODE) {
                _state.value = _state.value.copy(updateAvailable = manifest, updateChecked = true)
            } else {
                _state.value = _state.value.copy(updateChecked = true)
            }
        }
    }

    fun updateQuery(q: String) {
        _state.value = _state.value.copy(query = q, hits = search(q))
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
    private fun tokenMatch(hay: String, q: String): Boolean {
        val esc = Regex.escape(q)
        return Regex("(^|[^a-z0-9])$esc($|[^a-z0-9])", RegexOption.IGNORE_CASE).containsMatchIn(hay)
    }
    private fun lev(a: String, b: String): Int {
        val m = a.length; val n = b.length
        if (m == 0) return n; if (n == 0) return m
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) for (j in 1..n)
            dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        return dp[m][n]
    }
    private fun fuzzyMatch(hay: String, q: String): Boolean {
        val h = norm(hay); val t = norm(q)
        if (t.length < 3) return false
        if (h.contains(t)) return true
        val maxD = if (t.length <= 5) 1 else 2
        return h.split(" ").any { w -> kotlin.math.abs(w.length - t.length) <= maxD && lev(w, t) <= maxD }
    }
    private fun scoreString(hay: String, q: String, terms: List<String>): Int {
        val h = hay.lowercase()
        if (h == q) return 0
        if (terms.all { tokenMatch(h, it) }) return 1
        if (terms.all { h.contains(it) }) return 2
        if (terms.all { h.contains(it) || fuzzyMatch(h, it) }) return 3
        return -1
    }
    private fun priority(catName: String, ql: String): Int {
        val c = catName.lowercase()
        return when {
            (ql.contains("folder") || ql.contains("combo") || ql.contains("display")) && c.contains("folder") -> 0
            (ql.contains("tempered") || ql.contains("glass") || ql.contains("guard")) && c.contains("tempered") -> 0
            (ql.contains("oca") || ql.contains("touch")) && (c.contains("oca") || c.contains("touch")) -> 0
            ql.contains("battery") && c.contains("battery") -> 0
            ql.contains("connector") && c.contains("connector") -> 0
            ql.contains("frame") && c.contains("frame") -> 0
            ql.contains("back") && c.contains("back") -> 0
            ql.contains("flex") && c.contains("flex") -> 0
            ql.contains("sub") && c.contains("sub") -> 0
            ql.contains("sim") && c.contains("sim") -> 0
            ql.contains("camera") && c.contains("camera") -> 0
            c.contains("folder") -> 1
            else -> 2
        }
    }
    private fun search(q: String): List<SearchHit> {
        val cat = _state.value.catalog ?: return emptyList()
        val ql = norm(q)
        if (ql.isEmpty()) return emptyList()
        val terms = ql.split(" ").filter { it.isNotEmpty() }
        val out = mutableListOf<SearchHit>()
        for (c in cat.categories) for (b in c.brands) for (m in b.models) {
            val hay = "${c.name} ${b.name} $m"
            val sc = scoreString(hay, ql, terms)
            if (sc >= 0) out.add(SearchHit(c.name, b.name, m, sc, priority(c.name, ql)))
        }
        return out.sortedWith(compareBy({ it.priority }, { it.score }, { it.model.length })).take(200)
    }
}
