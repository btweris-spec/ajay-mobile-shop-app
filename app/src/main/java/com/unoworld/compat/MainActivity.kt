package com.unoworld.compat

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    private val vm: CatalogViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1D35B8))) {
                UnoworldApp(vm)
            }
        }
    }
}

fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(i)
    }
}

@Composable
fun UnoworldApp(vm: CatalogViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var screen by remember { mutableStateOf("home") }
    var activeCategory by remember { mutableStateOf<ModelCategory?>(null) }
    var activeBrand by remember { mutableStateOf<ModelBrand?>(null) }

    when (screen) {
        "home" -> HomeScreen(
            state = state,
            onCategory = { cat -> activeCategory = cat; activeBrand = null; screen = "brands" },
            onWhatsApp = { openUrl(context, "https://chat.whatsapp.com/JtZi1mf9amRApWXluBZsTz?s=cl&p=a&iam=2") },
            onRefresh = vm::refresh,
            onSearchOpen = { screen = "search" },
            onSeller = { screen = "seller" }
        )
        "brands" -> BrandScreen(category = activeCategory, onBack = { screen = "home" }, onBrand = { b -> activeBrand = b; screen = "models" })
        "models" -> ModelScreen(category = activeCategory, brand = activeBrand, onBack = { screen = "brands" })
        "search" -> SearchScreen(state = state, onQuery = vm::updateQuery, onBack = { screen = "home" })
        "seller" -> SellerScreen(onBack = { screen = "home" }, onSend = { url -> openUrl(context, url) })
        else -> FeedbackScreen(onBack = { screen = "home" }, onOpen = { url -> openUrl(context, url) })
    }
}

@Composable
fun HomeScreen(
    state: UiState,
    onCategory: (ModelCategory) -> Unit,
    onWhatsApp: () -> Unit,
    onRefresh: () -> Unit,
    onSearchOpen: () -> Unit,
    onSeller: () -> Unit
) {
    val context = LocalContext.current
    val categories = state.catalog?.categories ?: emptyList()
    LazyColumn(Modifier.fillMaxSize().background(Color(0xFF080F26)), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF0D1B4C), Color(0xFF152A7A), Color(0xFF080F26)))).padding(18.dp)) {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(if (state.liveOnline) Color(0xFF22C55E) else Color(0xFFF59E0B)))
                                Spacer(Modifier.width(6.dp))
                                Text(if (state.liveOnline) "LIVE CATALOG" else "OFFLINE CACHE", color = if (state.liveOnline) Color(0xFF86EFAC) else Color(0xFFFCD34D), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("AJAY MOBILE SHOP", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                            Text("RAEBARELI · UNOWORLD UNIVERSAL SUPPORT", color = Color(0xFFF59E0B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onRefresh) { Text("Sync", color = Color(0xFF93C5FD), fontWeight = FontWeight.Bold) }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1E293B)).border(1.dp, Color(0xFF334155), RoundedCornerShape(14.dp)).clickable { onSearchOpen() }.padding(16.dp, 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("SEARCH", color = Color(0xFF93C5FD), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                        Text("Model / Brand — e.g. 24 Folder, Vivo Y21", color = Color(0xFF94A3B8), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF128C7E)).clickable { onWhatsApp() }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("JOIN WHATSAPP COMMUNITY", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.weight(1f))
                        Text("JOIN →", color = Color(0xFFD1FAE5), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF7C2D12)).border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(14.dp)).clickable { onSeller() }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("SELLER UPDATE HUB", color = Color(0xFFFCD34D), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Send missing model compatibility", color = Color.White, fontSize = 12.sp)
                        }
                        Text("→", color = Color(0xFFFCD34D), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(18.dp, 16.dp)) {
                Text("UNIVERSAL LIST 2027", color = Color(0xFFF59E0B), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
                Text("Choose Category", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("${categories.size} categories · ${categories.sumOf { it.brands.size }} brands live", color = Color(0xFF94A3B8), fontSize = 12.sp)
            }
        }
        if (state.catalog == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFFF59E0B))
                }
            }
        } else {
            items(categories) { category -> CategoryCard(category) { onCategory(category) } }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(18.dp, 20.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF0F172A)).border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp)).padding(18.dp)) {
                Text("CONTACT & SUPPORT", color = Color(0xFFF59E0B), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(8.dp))
                Text("AJAY MOBILE SHOP", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Banduk Wali Gali, Ghanta Ghar, Raebareli, UP - 229001", color = Color(0xFF94A3B8), fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SupportChip("9651198682", Color(0xFF1D4ED8)) { openUrl(context, "tel:9651198682") }
                    SupportChip("7992173502", Color(0xFF1D4ED8)) { openUrl(context, "tel:7992173502") }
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

    Column(Modifier.fillMaxSize().background(Color(0xFF080F26))) {
        TopBar(title = "Seller Update Hub", subtitle = "Send model compatibility to AJAY MOBILE SHOP", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0F172A)).border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp)).padding(16.dp)) {
                    Text("ADD COMPATIBILITY DETAILS", color = Color(0xFFF59E0B), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                    Text("All fields go straight to WhatsApp as a formatted update message.", color = Color(0xFF94A3B8), fontSize = 12.sp)
                }
            }
            item { SellerField("Seller Name", "e.g. Ajay", sellerName) { sellerName = it } }
            item { SellerField("Shop Name & City", "e.g. AJAY MOBILE SHOP, Raebareli", shopName) { shopName = it } }
            item {
                Column {
                    Text("Category", color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF111A38)).border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp)).clickable { expanded = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(category, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text("▼", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            categories.forEach { c ->
                                DropdownMenuItem(text = { Text(c) }, onClick = { category = c; expanded = false })
                            }
                        }
                    }
                }
            }
            item { SellerField("Model", "e.g. Vivo Y21 / 24 Folder", model) { model = it } }
            item { SellerField("Compatible Models", "e.g. Y21, Y21s, Y33s", compatible) { compatible = it } }
            item { SellerField("Your WhatsApp Number (optional)", "e.g. 9651198682", phone) { phone = it } }
            item {
                val valid = sellerName.isNotBlank() && shopName.isNotBlank() && model.isNotBlank() && compatible.isNotBlank()
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (valid) Color(0xFF16A34A) else Color(0xFF334155)).clickable(enabled = valid) {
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
                    }.padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Send on WhatsApp →", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
fun SellerField(label: String, placeholder: String, value: String, onChange: (String) -> Unit) {
    Column {
        Text(label, color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            placeholder = { Text(placeholder, color = Color(0xFF64748B)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFFF59E0B),
                unfocusedBorderColor = Color(0xFF334155),
                focusedContainerColor = Color(0xFF111A38),
                unfocusedContainerColor = Color(0xFF111A38),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            )
        )
    }
}

@Composable
fun CategoryCard(category: ModelCategory, onClick: () -> Unit) {
    val accent = when {
        category.name.contains("folder", true) || category.name.contains("combo", true) -> Color(0xFF3B82F6)
        category.name.contains("glass", true) || category.name.contains("oca", true) -> Color(0xFF10B981)
        category.name.contains("battery", true) -> Color(0xFFF59E0B)
        category.name.contains("connector", true) -> Color(0xFF8B5CF6)
        category.name.contains("back", true) || category.name.contains("cover", true) -> Color(0xFFEC4899)
        else -> Color(0xFF64748B)
    }
    Row(Modifier.fillMaxWidth().padding(18.dp, 5.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF111A38)).border(1.dp, Color(0xFF1E2A55), RoundedCornerShape(14.dp)).clickable { onClick() }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Text(category.name.take(2).uppercase(), color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(category.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${category.brands.size} brands · ${category.brands.sumOf { it.models.size }} models", color = Color(0xFF94A3B8), fontSize = 12.sp)
        }
        Text("→", color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun BrandScreen(category: ModelCategory?, onBack: () -> Unit, onBrand: (ModelBrand) -> Unit) {
    if (category == null) return
    Column(Modifier.fillMaxSize().background(Color(0xFF080F26))) {
        TopBar(title = category.name, subtitle = "${category.brands.size} brand groups", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(category.brands) { brand ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF111A38)).border(1.dp, Color(0xFF1E2A55), RoundedCornerShape(12.dp)).clickable { onBrand(brand) }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(brand.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${brand.models.size} entries", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                    Text("→", color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun ModelScreen(category: ModelCategory?, brand: ModelBrand?, onBack: () -> Unit) {
    if (category == null || brand == null) return
    Column(Modifier.fillMaxSize().background(Color(0xFF080F26))) {
        TopBar(title = brand.name, subtitle = "${category.name} · ${brand.models.size} entries", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(brand.models) { model ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF111A38)).border(1.dp, Color(0xFF1E2A55), RoundedCornerShape(10.dp)).padding(14.dp)) {
                    Text(model, color = Color(0xFFE2E8F0), fontSize = 14.sp, lineHeight = 19.sp)
                }
            }
        }
    }
}

@Composable
fun SearchScreen(state: UiState, onQuery: (String) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color(0xFF080F26))) {
        TopBar(title = "Model Search", subtitle = "${state.hits.size} results", onBack = onBack)
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp),
            placeholder = { Text("Model, brand or category — e.g. 24 folder") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        if (state.query.isBlank()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Type a model or brand to search", color = Color(0xFF94A3B8), fontSize = 13.sp) }
        } else if (state.hits.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No verified match for \"${state.query}\"", color = Color(0xFFFCA5A5), fontSize = 14.sp) }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(state.hits) { hit ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF111A38)).border(1.dp, Color(0xFF1E2A55), RoundedCornerShape(12.dp)).padding(14.dp)) {
                        Text(hit.model, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("${hit.category} · ${hit.brand}", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun TopBar(title: String, subtitle: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF0D1B4C)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("←", color = Color(0xFFF59E0B), fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onBack() }.padding(end = 14.dp))
        Column {
            Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            Text(subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp)
        }
    }
}

@Composable
fun SupportChip(number: String, bg: Color, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(bg).clickable { onClick() }.padding(14.dp, 10.dp), contentAlignment = Alignment.Center) {
        Text(number, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
fun FeedbackScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(Color(0xFF080F26)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) { Text("← Back", color = Color(0xFFF59E0B)) }
        Spacer(Modifier.height(20.dp))
        Text("Your Feedback Matters!", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(12.dp))
        Text("Share missing models or compatibility corrections directly with AJAY MOBILE SHOP on WhatsApp.", textAlign = TextAlign.Center, color = Color(0xFFCBD5E1))
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF16A34A)).clickable {
            onOpen("https://wa.me/919651198682?text=" + URLEncoder.encode("AJAY MOBILE SHOP — Model Update Request", "UTF-8"))
        }.padding(14.dp), contentAlignment = Alignment.Center) { Text("WhatsApp · 9651198682", color = Color.White, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1D4ED8)).clickable { onOpen("tel:7992173502") }.padding(14.dp), contentAlignment = Alignment.Center) { Text("Call · 7992173502", color = Color.White, fontWeight = FontWeight.Bold) }
    }
}
