package com.unoworld.compat

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.net.URLEncoder

val Brand = Color(0xFF1D35B8)
val BrandLight = Color(0xFFEEF3FF)
val Gold = Color(0xFFB45309)
val Surface = Color(0xFFF7F8FC)
val Border = Color(0xFFE2E8F0)
val Muted = Color(0xFF64748B)
val Green = Color(0xFF16A34A)
val Ink = Color(0xFF0F172A)
val YellowHl = Color(0xFFFACC15)
val RedHl = Color(0xFFDC2626)

class MainActivity : ComponentActivity() {
    private val vm: CatalogViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Brand, background = Color.White, surface = Surface)) {
                PrimeApp(vm)
            }
        }
    }
}

fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
}

fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

fun tokenMatch(hay: String, q: String): Boolean {
    val esc = Regex.escape(q)
    return Regex("(^|[^a-z0-9])$esc($|[^a-z0-9])", RegexOption.IGNORE_CASE).containsMatchIn(hay)
}

fun levenshtein(a: String, b: String): Int {
    val m = a.length; val n = b.length
    if (m == 0) return n; if (n == 0) return m
    val dp = Array(m + 1) { IntArray(n + 1) }
    for (i in 0..m) dp[i][0] = i
    for (j in 0..n) dp[0][j] = j
    for (i in 1..m) for (j in 1..n)
        dp[i][j] = minOf(dp[i-1][j]+1, dp[i][j-1]+1, dp[i-1][j-1] + if (a[i-1]==b[j-1]) 0 else 1)
    return dp[m][n]
}

fun fuzzyMatch(hay: String, q: String): Boolean {
    val h = norm(hay); val t = norm(q)
    if (t.length < 3) return false
    if (h.contains(t)) return true
    val maxD = if (t.length <= 5) 1 else 2
    return h.split(" ").any { w -> kotlin.math.abs(w.length - t.length) <= maxD && levenshtein(w, t) <= maxD }
}

fun scoreString(hay: String, q: String, terms: List<String>): Int {
    val h = hay.lowercase()
    if (h == q) return 0
    if (terms.all { tokenMatch(h, it) }) return 1
    if (terms.all { h.contains(it) }) return 2
    if (terms.all { h.contains(it) || fuzzyMatch(h, it) }) return 3
    return -1
}

fun highlightMatch(text: String, query: String): AnnotatedString {
    val q = query.trim()
    if (q.isEmpty()) return AnnotatedString(text)
    val terms = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return AnnotatedString(text)
    val re = Regex(terms.joinToString("|") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
    val matches = re.findAll(text).toList()
    if (matches.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var last = 0
        for (m in matches) {
            val start = m.range.first
            val end = m.range.last + 1
            if (start > last) append(text.substring(last, start))
            withStyle(SpanStyle(background = YellowHl, color = RedHl, fontWeight = FontWeight.ExtraBold)) {
                append(text.substring(start, end))
            }
            last = end
        }
        if (last < text.length) append(text.substring(last))
    }
}

@Composable
fun PrimeApp(vm: CatalogViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var screen by remember { mutableStateOf("home") }
    var activeCategory by remember { mutableStateOf<ModelCategory?>(null) }
    var activeBrand by remember { mutableStateOf<ModelBrand?>(null) }

    when (screen) {
        "home" -> HomeScreen(
            state = state,
            onCategory = { cat -> activeCategory = cat; activeBrand = null; screen = "brands" },
            onWhatsApp = { openUrl(context, "https://whatsapp.com/channel/0029Vb9JVypDzgT84vHgL13P") },
            onInstagram = { openUrl(context, "https://instagram.com/prime_support_official") },
            onUpdateScreen = { screen = "update" },
            onRefresh = vm::refresh,
            onSearchOpen = { screen = "search" },
            onSeller = { screen = "seller" },
            onCall = { openUrl(context, it) },
            onUpdate = { url -> UpdateManager.startInAppUpdate(context, url, state.updateAvailable?.versionName ?: "") }
        )
        "brands" -> BrandScreen(category = activeCategory, onBack = { screen = "home" }, onBrand = { b -> activeBrand = b; screen = "models" })
        "models" -> ModelScreen(category = activeCategory, brand = activeBrand, onBack = { screen = "brands" })
        "search" -> SearchScreen(state = state, onQuery = vm::updateQuery, onBack = { screen = "home" })
        "seller" -> SellerScreen(onBack = { screen = "home" }, onSend = { url -> openUrl(context, url) })
        "update" -> UpdateScreen(state = state, onBack = { screen = "home" }, onCheck = { vm.checkUpdate() }, onInstall = { url, sha, onProgress, onStatus -> UpdateManager.startInAppUpdate(context, url, state.updateAvailable?.versionName ?: "", sha, onProgress, onStatus) }, onWebsite = { openUrl(context, "https://rajmobile.shop") })
        else -> FeedbackScreen(onBack = { screen = "home" }, onOpen = { url -> openUrl(context, url) })
    }
}

@Composable
fun HomeScreen(
    state: UiState,
    onCategory: (ModelCategory) -> Unit,
    onWhatsApp: () -> Unit,
    onInstagram: () -> Unit,
    onUpdateScreen: () -> Unit,
    onRefresh: () -> Unit,
    onSearchOpen: () -> Unit,
    onSeller: () -> Unit,
    onCall: (String) -> Unit,
    onUpdate: (String) -> Unit
) {
    val categories = state.catalog?.categories ?: emptyList()
    LazyColumn(Modifier.fillMaxSize().background(Color.White), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Brand).padding(18.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(if (state.liveOnline) Color(0xFF86EFAC) else Color(0xFFFCD34D)))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.liveOnline) "LIVE CATALOG" else "OFFLINE CACHE", color = Color.White.copy(alpha = 0.85f), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painter = painterResource(id = R.drawable.prime_logo), contentDescription = "PRIME SUPPORT", modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)))
                            Spacer(Modifier.width(8.dp))
                            Text("AJAY MOBILE SHOP", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, letterSpacing = 0.5.sp)
                        }
                        Text("RAEBARELI · PRIME SUPPORT UNIVERSAL", color = Color(0xFFFCD34D), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                    TextButton(onClick = onRefresh) { Text("Sync", color = Color.White, fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).clickable { onSearchOpen() }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("SEARCH", color = Brand, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.width(10.dp))
                    Text("Model / Brand — e.g. 24 Folder, Vivo Y20", color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item {
            state.updateAvailable?.let { upd ->
                Row(
                    Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(12.dp)).background(Green).clickable { onUpdate(upd.apkUrl) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("UPDATE AVAILABLE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("Version ${upd.versionName} — tap to install", color = Color.White, fontSize = 13.sp)
                    }
                    Text("TAP TO UPDATE", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
        item {
            Column(Modifier.padding(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Green).clickable { onWhatsApp() }.padding(12.dp), contentAlignment = Alignment.Center) {
                        Text("WhatsApp Channel", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(BrandLight).border(1.dp, Brand.copy(alpha = 0.3f), RoundedCornerShape(12.dp)).clickable { onSeller() }.padding(12.dp), contentAlignment = Alignment.Center) {
                        Text("Seller Update Hub", color = Brand, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color(0xFFDD2A7B)).clickable { onInstagram() }.padding(12.dp), contentAlignment = Alignment.Center) {
                        Text("Instagram", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Brand).clickable { onUpdateScreen() }.padding(12.dp), contentAlignment = Alignment.Center) {
                        Text("Check Update", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("UNIVERSAL LIST 2027", color = Gold, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                Text("Categories", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                Text("${categories.size} categories · ${categories.sumOf { it.brands.size }} brands live", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
            }
        }
        if (state.catalog == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Brand) }
            }
        } else {
            items(categories) { category -> CategoryCard(category) { onCategory(category) } }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(14.dp)).background(Surface).border(1.dp, Border, RoundedCornerShape(14.dp)).padding(16.dp)) {
                Text("CONTACT & SUPPORT", color = Brand, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                Spacer(Modifier.height(6.dp))
                Text("AJAY MOBILE SHOP", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                Text("Banduk Wali Gali, Ghanta Ghar, Raebareli, UP - 229001", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SupportChip("9651198682") { onCall("tel:9651198682") }
                    SupportChip("7992173502") { onCall("tel:7992173502") }
                    SupportChip("7889275113") { onCall("tel:7889275113") }
                }
            }
        }
    }
}

@Composable
fun BrandScreen(category: ModelCategory?, onBack: () -> Unit, onBrand: (ModelBrand) -> Unit) {
    if (category == null) return
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, category.brands) {
        if (query.isBlank()) category.brands
        else {
            val q = norm(query)
            val terms = q.split(" ").filter { it.isNotEmpty() }
            category.brands.filter { b -> scoreString("${category.name} ${b.name}", q, terms) >= 0 }
        }
    }
    Column(Modifier.fillMaxSize().background(Color.White)) {
        TopBar(title = category.name, subtitle = "${filtered.size} brand groups", onBack = onBack)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Search brand — e.g. vivo, redmi, samsung") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            trailingIcon = { if (query.isNotBlank()) TextButton(onClick = { query = "" }) { Text("Clear", color = Brand) } }
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered) { brand ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface)
                        .border(1.dp, Border, RoundedCornerShape(12.dp))
                        .clickable { onBrand(brand) }.padding(15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(highlightMatch(brand.name, query), color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${brand.models.size} entries", color = Muted, fontSize = 12.sp)
                    }
                    Text("→", color = Brand, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun ModelScreen(category: ModelCategory?, brand: ModelBrand?, onBack: () -> Unit) {
    if (category == null || brand == null) return
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, brand.models) {
        val q = norm(query)
        if (q.isEmpty()) brand.models
        else {
            val terms = q.split(" ").filter { it.isNotEmpty() }
            brand.models
                .mapIndexed { i, m -> Triple(m, i, scoreString("${category.name} ${brand.name} $m", q, terms)) }
                .filter { it.third >= 0 }
                .sortedWith(compareBy({ it.third }, { it.second }))
                .map { it.first }
        }
    }
    Column(Modifier.fillMaxSize().background(Color.White)) {
        TopBar(title = brand.name, subtitle = "${category.name} · ${filtered.size} entries", onBack = onBack)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Search model — e.g. y20 folder, y20 glass") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            trailingIcon = { if (query.isNotBlank()) TextButton(onClick = { query = "" }) { Text("Clear", color = Brand) } }
        )
        if (query.isNotBlank() && filtered.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color.White)
                    .border(1.dp, Border, RoundedCornerShape(12.dp)).padding(12.dp)
            ) {
                Text("TOP MATCH", color = Green, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(4.dp))
                Text(highlightMatch(filtered.first(), query), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp)
            }
        }
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No verified match for \"$query\"", color = RedHl, fontSize = 14.sp) }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered) { model ->
                    val isExact = query.isNotBlank() && model.trim().lowercase() == query.trim().lowercase()
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (isExact) BrandLight else Surface)
                            .border(1.dp, if (isExact) Brand else Border, RoundedCornerShape(10.dp))
                            .padding(14.dp)
                    ) {
                        Column {
                            if (isExact) Text("EXACT MATCH", color = Brand, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Text(highlightMatch(model, query), color = Ink, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = if (isExact) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchScreen(state: UiState, onQuery: (String) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.White)) {
        TopBar(title = "Model Search", subtitle = "${state.hits.size} results across catalog", onBack = onBack)
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp),
            placeholder = { Text("Model, brand or category — e.g. y20 folder, sam tray") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp)
        )
        if (state.query.isNotBlank() && state.hits.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color.White)
                    .border(1.dp, Border, RoundedCornerShape(12.dp)).padding(12.dp)
            ) {
                Text("TOP MATCH", color = Green, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(4.dp))
                val top = state.hits.first()
                Text(highlightMatch(top.model, state.query), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp)
                Text("${top.category} · ${top.brand}", color = Muted, fontSize = 11.sp)
            }
        }
        if (state.query.isBlank()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Type a model or brand to search", color = Muted, fontSize = 13.sp) }
        } else if (state.hits.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No verified match for \"${state.query}\"", color = RedHl, fontSize = 14.sp) }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(state.hits) { hit ->
                    val isExact = hit.model.trim().lowercase() == state.query.trim().lowercase()
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (isExact) BrandLight else Surface)
                            .border(1.dp, if (isExact) Brand else Border, RoundedCornerShape(10.dp))
                            .padding(14.dp)
                    ) {
                        if (isExact) Text("EXACT MATCH", color = Brand, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(highlightMatch(hit.model, state.query), color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("${hit.category} · ${hit.brand}", color = Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun SellerScreen(onBack: () -> Unit, onSend: (String) -> Unit) {
    var sellerName by remember { mutableStateOf("") }
    var shopName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("FOLDER / DISPLAY / COMBO") }
    var model by remember { mutableStateOf("") }
    var compatible by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    val categories = listOf("FOLDER / DISPLAY / COMBO", "TEMPERED / GLASS GUARD", "TOUCH / OCA GLASS", "DISPLAY CONNECTOR", "BATTERY LIST", "FRAME / MIDDLE FRAME", "BACK COVER", "POWER VOLUME FLEX", "CHARGING SUB BOARD", "SIM TRAY / CAMERA GLASS")

    Column(Modifier.fillMaxSize().background(Color.White)) {
        TopBar(title = "Seller Update Hub", subtitle = "Send model compatibility to AJAY MOBILE SHOP", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SellerField("Seller Name", "e.g. Ajay", sellerName) { sellerName = it } }
            item { SellerField("Shop Name & City", "e.g. AJAY MOBILE SHOP, Raebareli", shopName) { shopName = it } }
            item {
                Column {
                    Text("Category", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Surface).border(1.dp, Border, RoundedCornerShape(10.dp)).clickable { expanded = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(category, color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text("▼", color = Muted, fontSize = 12.sp)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            categories.forEach { c -> DropdownMenuItem(text = { Text(c) }, onClick = { category = c; expanded = false }) }
                        }
                    }
                }
            }
            item { SellerField("Model", "e.g. Vivo Y20 / 24 Folder", model) { model = it } }
            item { SellerField("Compatible Models", "e.g. Y20, Y20i, Y20s", compatible) { compatible = it } }
            item { SellerField("Your WhatsApp Number (optional)", "e.g. 9651198682", phone) { phone = it } }
            item {
                val valid = sellerName.isNotBlank() && shopName.isNotBlank() && model.isNotBlank() && compatible.isNotBlank()
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (valid) Green else Color(0xFFCBD5E1)).clickable(enabled = valid) {
                        val msg = listOf(
                            "*AJAY MOBILE SHOP — MODEL UPDATE*",
                            "Seller: $sellerName",
                            "Shop: $shopName",
                            "Category: $category",
                            "Model: $model",
                            "Compatible Models: $compatible",
                            "Seller Contact: ${phone.ifBlank { "9651198682" }}"
                        ).joinToString("\n")
                        onSend("https://wa.me/919651198682?text=" + URLEncoder.encode(msg, "UTF-8"))
                    }.padding(15.dp),
                    contentAlignment = Alignment.Center
                ) { Text("Send on WhatsApp →", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            }
        }
    }
}

@Composable
fun SellerField(label: String, placeholder: String, value: String, onChange: (String) -> Unit) {
    Column {
        Text(label, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            placeholder = { Text(placeholder, color = Color(0xFF94A3B8)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Brand,
                unfocusedBorderColor = Border,
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedTextColor = Ink,
                unfocusedTextColor = Ink
            )
        )
    }
}

@Composable
fun CategoryCard(category: ModelCategory, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp)).background(Surface)
            .border(1.dp, Border, RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(BrandLight), contentAlignment = Alignment.Center) {
            Text(category.name.take(2).uppercase(), color = Brand, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(category.name, color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${category.brands.size} brands · ${category.brands.sumOf { it.models.size }} models", color = Muted, fontSize = 12.sp)
        }
        Text("→", color = Brand, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TopBar(title: String, subtitle: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Brand).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("←", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onBack() }.padding(end = 14.dp))
        Column {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, fontFamily = FontFamily.Serif)
            Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
        }
    }
}

@Composable
fun SupportChip(number: String, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Brand).clickable { onClick() }.padding(horizontal = 10.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(number, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}

@Composable
fun UpdateScreen(
    state: UiState,
    onBack: () -> Unit,
    onCheck: () -> Unit,
    onInstall: (String, String, (Int) -> Unit, (String) -> Unit) -> Unit,
    onWebsite: () -> Unit
) {
    var progress by remember { mutableStateOf(0) }
    var statusText by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Color.White).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) { Text("← Back", color = Brand) }
        Spacer(Modifier.height(16.dp))
        Text("AJAY MOBILE SHOP", color = Brand, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
        Text("App Update", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
        Spacer(Modifier.height(8.dp))
        Text("Current version: ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))

        if (!state.updateChecked) {
            Text("Checking for updates…", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand).clickable { onCheck() }.padding(14.dp), contentAlignment = Alignment.Center) {
                Text("Check Now", color = Color.White, fontWeight = FontWeight.Bold)
            }
        } else if (state.updateAvailable == null) {
            Text("You are on the latest version.", color = Green, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand).clickable { onCheck() }.padding(14.dp), contentAlignment = Alignment.Center) {
                Text("Check Again", color = Color.White, fontWeight = FontWeight.Bold)
            }
        } else {
            val upd = state.updateAvailable!!
            Text("New version available: ${upd.versionName}", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (upd.releaseNotes.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(upd.releaseNotes, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(16.dp))

            if (downloading) {
                Column(Modifier.fillMaxWidth()) {
                    Text(statusText.ifEmpty { "Downloading… $progress%" }, color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp), color = Green, trackColor = BrandLight)
                    Spacer(Modifier.height(6.dp))
                    Text("$progress%", color = Muted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
            } else {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Green).clickable {
                    downloading = true
                    progress = 0
                    statusText = "Starting download…"
                    onInstall(upd.apkUrl, upd.sha256, { pct -> progress = pct }, { st -> statusText = st })
                }.padding(16.dp), contentAlignment = Alignment.Center) {
                    Text("Update Now — ${upd.versionName}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BrandLight).border(1.dp, Brand.copy(alpha = 0.3f), RoundedCornerShape(12.dp)).clickable { onBack() }.padding(14.dp), contentAlignment = Alignment.Center) {
                    Text("Later", color = Brand, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BrandLight).border(1.dp, Brand.copy(alpha = 0.3f), RoundedCornerShape(12.dp)).clickable { onWebsite() }.padding(14.dp), contentAlignment = Alignment.Center) {
            Text("Visit Website", color = Brand, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun FeedbackScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.White).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) { Text("← Back", color = Brand) }
        Spacer(Modifier.height(20.dp))
        Text("Your Feedback Matters!", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
        Spacer(Modifier.height(12.dp))
        Text("Share missing models or compatibility corrections directly with AJAY MOBILE SHOP on WhatsApp.", textAlign = TextAlign.Center, color = Muted)
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Green).clickable {
            onOpen("https://wa.me/919651198682?text=" + URLEncoder.encode("AJAY MOBILE SHOP — Model Update Request", "UTF-8"))
        }.padding(14.dp), contentAlignment = Alignment.Center) { Text("WhatsApp · 9651198682", color = Color.White, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand).clickable { onOpen("tel:7992173502") }.padding(14.dp), contentAlignment = Alignment.Center) { Text("Call · 7992173502", color = Color.White, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFDD2A7B)).clickable { onOpen("https://instagram.com/prime_support_official") }.padding(14.dp), contentAlignment = Alignment.Center) { Text("Instagram · @prime_support_official", color = Color.White, fontWeight = FontWeight.Bold) }
    }
}
