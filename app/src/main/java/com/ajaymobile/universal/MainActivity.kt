package com.ajaymobile.universal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: CatalogViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1D35B8))) {
                AppRoot(vm)
            }
        }
    }
}

@Composable
fun AppRoot(vm: CatalogViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    val hubs = listOf(
        "FOLDER / DISPLAY / COMBO" to "folder",
        "TEMPERED / GLASS GUARD" to "tempered",
        "TOUCH / OCA GLASS" to "oca",
        "DISPLAY CONNECTOR" to "connector",
        "BATTERY LIST" to "battery",
        "FRAME / MIDDLE FRAME" to "frame",
        "BACK COVER" to "back cover",
        "POWER VOLUME FLEX" to "flex",
        "CHARGING SUB BOARD" to "sub board",
        "SIM TRAY / SIM SLOT" to "sim tray",
        "CAMERA GLASS" to "camera glass"
    )
    var screen by remember { mutableStateOf("home") }
    when (screen) {
        "home" -> LazyColumn(Modifier.fillMaxSize().background(Color.White)) {
            item {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("AJAY MOBILE SHOP", color = Color(0xFF1D35B8), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Universal Mobile Parts Compatibility", color = Color(0xFF7A5900), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(16.dp))
                    Pill("Join WhatsApp Channel", Color(0xFF16A34A)) {
                        uri.openUri("https://chat.whatsapp.com/JtZi1mf9amRApWXluBZsTz?s=cl&p=a&iam=2")
                    }
                    Spacer(Modifier.height(8.dp))
                    Pill("Send Your Personal Request", Color(0xFFDC2626)) { screen = "feedback" }
                }
            }
            item {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = vm::updateQuery,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = { Text("Search Model / Brand — e.g. 24 folder") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            }
            item {
                Text("Universal List 2027", modifier = Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center, color = Color(0xFF1D35B8), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            items(hubs) { (title, key) ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                        .background(Color(0xFFEFF3FF), RoundedCornerShape(14.dp))
                        .clickable { vm.selectHub(key) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, color = Color(0xFF1D35B8), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
            }
            if (state.query.isNotBlank()) {
                item {
                    Text("${state.hits.size} matches for \"${state.query}\"", modifier = Modifier.padding(16.dp), fontWeight = FontWeight.Bold)
                }
                items(state.hits.take(50)) { hit ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).background(Color(0xFFF8FAFC), RoundedCornerShape(10.dp)).padding(12.dp)) {
                        Text(hit.model, fontWeight = FontWeight.Bold)
                        Text("${hit.category} · ${hit.brand}", color = Color(0xFF64748B), fontSize = 12.sp)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (state.liveOnline) "Live · Online" else "Offline Cache", color = if (state.liveOnline) Color(0xFF16A34A) else Color(0xFFDC2626), fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = vm::refresh) { Text("Refresh") }
                }
            }
        }
        else -> Column(Modifier.fillMaxSize().background(Color.White).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TextButton(onClick = { screen = "home" }, modifier = Modifier.align(Alignment.Start)) { Text("← Back") }
            Text("Your Feedback Matters!", color = Color(0xFF1D35B8), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(12.dp))
            Text("Share missing models with AJAY MOBILE SHOP on WhatsApp.", textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Pill("WhatsApp · 9651198682", Color(0xFF16A34A)) {
                uri.openUri("https://wa.me/919651198682?text=" + java.net.URLEncoder.encode("AJAY MOBILE SHOP — Model Update Request", "UTF-8"))
            }
            Spacer(Modifier.height(8.dp))
            Pill("Call · 7992173502", Color(0xFF1D35B8)) { uri.openUri("tel:7992173502") }
        }
    }
}

@Composable
fun Pill(text: String, bg: Color, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp).background(bg, RoundedCornerShape(50)).clickable { onClick() }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}
