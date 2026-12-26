package com.unoworld.compat

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.platform.LocalFocusManager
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
val Green = Color(0xFF087453)
val Ink = Color(0xFF0F172A)
val YellowHl = Color(0xFFFFE5A0)
val RedHl = Color(0xFF713500)

class MainActivity : ComponentActivity() {
    private val vm: CatalogViewModel by viewModels()
    override fun onStart() {
        super.onStart()
        vm.startWatching()
    }

    override fun onStop() {
        vm.stopWatching()
        super.onStop()
    }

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

private fun openAdmin(context: android.content.Context) {
    // Let the browser handle login cookies, backups and the return to the app.
    val page = Uri.parse("https://rajmobile.shop/admin?from=app")
    val tab = Intent(Intent.ACTION_VIEW,page).apply {
        putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION",null) })
        putExtra("android.support.customtabs.extra.TOOLBAR_COLOR",0xff0b214f.toInt())
        putExtra("android.support.customtabs.extra.TITLE_VISIBILITY",1)
    }
    runCatching { context.startActivity(tab) }.onFailure { openUrl(context,page.toString()) }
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

private val partIcons = listOf(
    R.drawable.ic_screen, R.drawable.ic_shield, R.drawable.ic_layers, R.drawable.ic_chip,
    R.drawable.ic_battery, R.drawable.ic_frame, R.drawable.ic_cover, R.drawable.ic_power,
    R.drawable.ic_port, R.drawable.ic_sim, R.drawable.ic_camera, R.drawable.ic_speaker,
    R.drawable.ic_panel, R.drawable.ic_flex, R.drawable.ic_finger
)
private val accents = listOf(Brand, Color(0xff007965), Color(0xff7541b7),Color(0xffb84c16), Color(0xff007154),Color(0xff125e9c))
private fun categoryLabel(name:String) = title(cleanSpace(name.replace("/"," / "))).removeSuffix(" List")
private fun entries(n:Int) = if (n==0) SOON else if (n==1) "1 entry" else "$n entries"
@Composable private fun Glyph(id:Int, tint:Color, size:Int=22,label:String?=null) {
    Icon(painterResource(id), contentDescription=label, tint=tint, modifier=Modifier.size(size.dp))
}
@Composable private fun PartIcon(index:Int) {
    val color = accents[index % accents.size]
    Box(Modifier.size(38.dp).background(color.copy(alpha=.095f),RoundedCornerShape(11.dp)), contentAlignment=Alignment.Center) {
        Glyph(partIcons.getOrElse(index){ R.drawable.ic_layers },color)
    }
}
@Composable
fun PrimeApp(vm: CatalogViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var screen by rememberSaveable { mutableStateOf("home") }
    var categoryName by rememberSaveable { mutableStateOf("") }
    var brandName by rememberSaveable { mutableStateOf("") }
    val cats = state.catalog?.categories.orEmpty()
    val cat = cats.firstOrNull { it.name == categoryName }
    val brand = cat?.brands?.firstOrNull { it.name == brandName }
    val homeState = rememberLazyListState()
    val brandState = rememberLazyListState()
    var brandQuery by rememberSaveable { mutableStateOf("") }
    var modelQuery by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf("") }
    var listView by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val filter = when(screen) {
        "models" -> modelQuery
        "brands" -> brandQuery
        "search" -> state.query
        else -> ""
    }
    val back: () -> Unit = {
        focus.clearFocus(force=true)
        when (backAction(screen,filter,expanded.isNotEmpty())) {
            BackAction.COLLAPSE -> expanded = ""
            BackAction.CLEAR -> when(screen) {
                "models" -> modelQuery = ""
                "brands" -> brandQuery = ""
                else -> vm.updateQuery("")
            }
            BackAction.BRANDS -> { brandName=""; screen = if(cat!=null) "brands" else "home" }
            BackAction.HOME -> { brandQuery=""; modelQuery=""; categoryName=""; brandName=""; screen="home" }
            BackAction.EXIT -> Unit
        }
    }
    BackHandler(enabled=screen!="home",onBack=back)
    LaunchedEffect(state.catalog,screen) {
        if (state.catalog != null && (screen=="brands" || screen=="models")) {
            if (cat==null) { screen="home"; expanded=""; brandQuery=""; modelQuery="" }
            else if (screen=="models" && brand==null) { screen="brands"; expanded=""; modelQuery="" }
        }
    }
    Column(Modifier.fillMaxSize().background(Surface).safeDrawingPadding().imePadding()) {
        when (screen) {
            "home" -> {
                val columns = if (listView) 1 else if (LocalConfiguration.current.screenWidthDp >= 650) 3 else 2
                LazyColumn(Modifier.fillMaxSize(),state=homeState,contentPadding=PaddingValues(bottom=24.dp)) {
                    item {
                        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xff0b214f),Color(0xff1d49bc)))).padding(18.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Image(painterResource(R.mipmap.ic_launcher),null,Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
                                Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                                    Text("Prime Support",color=Color.White,fontSize=21.sp,fontWeight=FontWeight.ExtraBold)
                                    Text("AJAY MOBILE SHOP · RAEBARELI",color=Color(0xffcadbff),fontSize=10.sp,letterSpacing=.7.sp,fontWeight=FontWeight.Bold)
                                }
                                IconButton(onClick=vm::refresh,enabled=!state.syncing) {
                                    if(state.syncing) CircularProgressIndicator(Modifier.size(20.dp),color=Color.White,strokeWidth=2.dp)
                                    else Glyph(R.drawable.ic_refresh,Color.White,22,"Sync catalog")
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                            Text("Find compatible parts",fontSize=25.sp,lineHeight=31.sp,fontWeight=FontWeight.Bold,color=Color.White)
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).clickable { screen="search" }.padding(15.dp),verticalAlignment=Alignment.CenterVertically) {
                                Glyph(R.drawable.ic_search,Brand,21)
                                Text("Search Y20, A15, BLP923…",Modifier.weight(1f).padding(start=10.dp),color=Muted,fontSize=14.sp)
                                Glyph(R.drawable.ic_arrow,Brand,16)
                            }
                            Row(Modifier.fillMaxWidth().padding(top=12.dp),verticalAlignment=Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).background(if(state.liveOnline) Color(0xff67ebbb) else Color(0xffffd479),CircleShape))
                                val checked = remember(state.checkedAt) {
                                    if (state.checkedAt == 0L) "" else android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(state.checkedAt))
                                }
                                Text(if (state.syncing) "Syncing…" else if(state.liveOnline) "Live · "+checked else "Offline catalog",Modifier.padding(start=6.dp),color=Color.White,fontSize=12.sp)
                                Spacer(Modifier.weight(1f))
                                Text(cats.sumOf { it.brands.sumOf { b -> b.count } }.toString()+" entries",color=Color.White,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                    state.updateAvailable?.let { update -> item {
                        Button(onClick={screen="update"},modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp)) {
                            Text("Update to "+update.versionName)
                        }
                    }}
                    item {
                        Row(Modifier.padding(start=16.dp,end=8.dp,top=14.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text("Categories",fontSize=20.sp,fontWeight=FontWeight.Bold,color=Ink)
                            Text("  "+cats.size,color=Muted,fontSize=15.sp)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick={ listView=!listView; homeState.requestScrollToItem(0) }) {
                                Glyph(if(listView) R.drawable.ic_grid else R.drawable.ic_list,Brand,18)
                                Text(if(listView) "  Grid view" else "  List view",fontSize=13.sp)
                            }
                        }
                    }
                    item {
                        Row(Modifier.padding(start=15.dp,end=15.dp,bottom=12.dp).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick={screen="seller"},modifier=Modifier.weight(1f),contentPadding=PaddingValues(7.dp)) { Text("Seller update",fontSize=13.sp) }
                            OutlinedButton(onClick={openAdmin(context)},modifier=Modifier.weight(1f),contentPadding=PaddingValues(7.dp)) { Text("Admin panel",fontSize=13.sp) }
                        }
                    }
                    items(cats.chunked(columns)) { line ->
                        Row(Modifier.fillMaxWidth().padding(horizontal=15.dp).padding(bottom=10.dp).height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            line.forEach { c ->
                                val index = cats.indexOf(c)
                                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color.White)
                                    .border(1.dp,Border,RoundedCornerShape(16.dp)).clickable {
                                        categoryName=c.name; brandName=""; brandQuery=""; brandState.requestScrollToItem(0); screen="brands"
                                    }.padding(13.dp)) {
                                    val count = c.brands.sumOf { it.count }
                                    if (listView) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                            PartIcon(index)
                                            Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                                                Text(categoryLabel(c.name),fontSize=15.sp,fontWeight=FontWeight.Bold,color=Ink)
                                                Text(entries(count),fontSize=12.sp,color=if(count==0) Gold else Muted)
                                            }
                                            Glyph(R.drawable.ic_arrow,Muted,16)
                                        }
                                    } else {
                                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                                            PartIcon(index); Glyph(R.drawable.ic_arrow,Muted,16)
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Text(categoryLabel(c.name),fontSize=14.sp,lineHeight=19.sp,fontWeight=FontWeight.Bold,color=Ink)
                                        Spacer(Modifier.height(4.dp))
                                        Text(entries(count),fontSize=12.sp,fontWeight=FontWeight.Medium,color=if (count==0) Gold else Muted)
                                    }
                                }
                            }
                            repeat(columns-line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    item {
                        Column(Modifier.padding(16.dp).fillMaxWidth().background(Color.White,RoundedCornerShape(16.dp)).padding(16.dp)) {
                            Text("Ajay Mobile Shop",fontWeight=FontWeight.Bold,fontSize=18.sp,color=Ink)
                            Text("Banduk Wali Gali, Ghanta Ghar, Raebareli, UP 229001",fontSize=13.sp,color=Muted)
                            Spacer(Modifier.height(8.dp))
                            listOf("9651198682","7992173502","7889275113").forEach { phone ->
                                TextButton(onClick={ openUrl(context,"tel:"+phone) }) { Text("Call "+phone) }
                            }
                            OutlinedButton(onClick={ openUrl(context,"https://whatsapp.com/channel/0029Vb9JVypDzgT84vHgL13P") },modifier=Modifier.fillMaxWidth()) { Text("WhatsApp Channel") }
                            OutlinedButton(onClick={ openUrl(context,"https://instagram.com/prime_support_official") },modifier=Modifier.fillMaxWidth()) { Text("Instagram") }
                            TextButton(onClick={screen="update"},modifier=Modifier.fillMaxWidth()){ Text("Check for updates · "+BuildConfig.VERSION_NAME) }
                        }
                    }
                }
            }
            "brands" -> {
                val filtered = remember(cat,brandQuery) {
                    val terms = words(brandQuery)
                    cat?.brands.orEmpty().filter { b -> terms.isEmpty() || score(norm(b.name),terms)>=0 }
                }
                TopBar(categoryLabel(categoryName),filtered.size.toString()+" brand groups",back)
                SearchBox(brandQuery, {brandQuery=it}, "Find a brand")
                if (filtered.isEmpty()) Message(if(brandQuery.isBlank()) SOON else "No matching brand")
                LazyColumn(state=brandState,contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    items(filtered) { b ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp,Border,RoundedCornerShape(14.dp))
                            .clickable { focus.clearFocus(); brandName=b.name; modelQuery=""; expanded=""; screen="models" }.padding(15.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(highlightMatch(b.name,brandQuery),color=Ink,fontSize=15.sp,fontWeight=FontWeight.Bold)
                                Text(entries(b.count),fontSize=13.sp,color=if (b.count>0) Muted else Gold)
                            }
                            Glyph(R.drawable.ic_arrow,Muted,18)
                        }
                    }
                }
            }
            "models" -> {
                val query = modelQuery
                val hits = remember(query,brand,cat) {
                    val terms = words(query)
                    brand?.models.orEmpty().filter { it!=SOON }.mapNotNull { row ->
                        val text = norm(categoryName+" "+brandName+" "+rowText(row))
                        if (terms.isEmpty() || score(text,terms)>=0) SearchHit(categoryName,brandName,row,text) else null
                    }
                }
                TopBar(brandName,categoryLabel(categoryName)+" · "+(if(query.isNotBlank()&&hits.isEmpty()) "0 matches" else entries(hits.size)),back)
                if ((brand?.count ?: 0)==0) Message(SOON)
                else {
                    SearchBox(query,{modelQuery=it; expanded=""},"Filter by model")
                    Results(hits,query,query.isBlank() && brand?.models?.lastOrNull()==SOON,expanded){expanded=it}
                }
            }
            "search" -> {
                TopBar("Search parts",state.hits.size.toString()+" matching entries",back)
                SearchBox(state.query,{ expanded=""; vm.updateQuery(it) },"Try Y20 folder or Samsung battery",true)
                if(state.query.isBlank()) {
                    Text("Try a search",Modifier.padding(20.dp),fontWeight=FontWeight.SemiBold,color=Muted)
                    listOf("Y20 folder","Samsung battery","Redmi glass","iPhone SIM tray").forEach { ex ->
                        TextButton(onClick={vm.updateQuery(ex)},modifier=Modifier.padding(horizontal=14.dp)){Text(ex)}
                    }
                } else Results(state.hits,state.query,false,expanded){expanded=it}
            }
            "seller" -> SellerScreen(back,{ url -> openUrl(context,url) },cats.map { categoryLabel(it.name) })
            "update" -> UpdateScreen(state,back,vm::checkUpdate,{ url,sha,progress,status ->
                UpdateManager.startInAppUpdate(context,url,state.updateAvailable?.versionName ?: "",sha,progress,status)
            },{ openUrl(context,"https://rajmobile.shop") })
        }
    }
}

@Composable private fun TopBar(label:String,sub:String,back:()->Unit) {
    Row(Modifier.fillMaxWidth().background(Color.White).padding(start=4.dp,end=14.dp,top=10.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically) {
        IconButton(onClick=back) { Glyph(R.drawable.ic_back,Brand,23,"Back") }
        Column(Modifier.weight(1f)) {
            Text(label,color=Ink,fontWeight=FontWeight.Bold,fontSize=18.sp)
            Text(sub,color=Muted,fontSize=12.sp)
        }
    }
}
@Composable private fun SearchBox(q:String,change:(String)->Unit,hint:String,focus:Boolean=false) {
    val requester=remember{FocusRequester()}
    OutlinedTextField(value=q,onValueChange=change,singleLine=true,
        leadingIcon={Glyph(R.drawable.ic_search,Brand,20)},
        placeholder={Text(hint,maxLines=1,fontSize=14.sp,overflow=TextOverflow.Ellipsis)},
        trailingIcon={if (q.isNotEmpty()) TextButton(onClick={change("")}){Text("Clear")}},
        modifier=Modifier.padding(start=16.dp,end=16.dp,top=12.dp).fillMaxWidth().focusRequester(requester),
        shape=RoundedCornerShape(14.dp),colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=Border,unfocusedContainerColor=Color.White,focusedContainerColor=Color.White))
    LaunchedEffect(focus) { if(focus) requester.requestFocus() }
}
@Composable private fun Message(label:String) {
    Column(Modifier.fillMaxWidth().padding(28.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Glyph(if(label==SOON) R.drawable.ic_layers else R.drawable.ic_search,Brand,30)
        Spacer(Modifier.height(12.dp))
        Text(label,color=Ink,fontSize=18.sp,fontWeight=FontWeight.Bold)
        Text(if(label==SOON) "Model details will appear here once added." else "Try another model or brand.",color=Muted,fontSize=13.sp,textAlign=TextAlign.Center)
    }
}
@Composable private fun Results(hits:List<SearchHit>,query:String,pending:Boolean,expandedKey:String,toggle:(String)->Unit) {
    if (hits.isEmpty()) { Message("No matching model"); return }
    val clip = LocalClipboardManager.current
    val ctx=LocalContext.current
    val scroll=rememberLazyListState()
    LaunchedEffect(query){scroll.scrollToItem(0)}
    LazyColumn(state=scroll,contentPadding=PaddingValues(15.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        itemsIndexed(hits) { i, hit ->
            val text=remember(hit.model){rowText(hit.model)}
            val label=categoryLabel(hit.category)+" · "+hit.brand
            val shared=label+"\n"+text+"\nhttps://rajmobile.shop"
            val modelKey = hit.category + "/" + hit.brand + "/" + hit.model
            val expanded = modelKey == expandedKey
            val long = text.length>240
            val match=remember(text,query){
                val terms=words(query)
                text.split('=').firstOrNull { v -> terms.any { token -> v.contains(token,true) } }?.trim()
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color.White).border(1.dp,Border,RoundedCornerShape(15.dp)).padding(horizontal=14.dp,vertical=10.dp)){
                if(i==0 && query.isNotBlank()) Text("TOP MATCH",fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp,color=Color(0xff087056))
                Text(label,fontSize=12.sp,fontWeight=FontWeight.SemiBold,color=Brand)
                Spacer(Modifier.height(8.dp))
                if(long && !expanded && match!=null && text.indexOf(match)>90)
                    Text(highlightMatch(match,query),color=Ink,fontWeight=FontWeight.Bold,fontSize=15.sp)
                Text(highlightMatch(text,query),fontSize=15.sp,lineHeight=23.sp,color=Ink,
                    maxLines=if(long && !expanded) 5 else Int.MAX_VALUE,overflow=TextOverflow.Ellipsis)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    if(long) TextButton(onClick={toggle(if (expanded) "" else modelKey)}){ Text(if(expanded)"Show less" else "Show all") }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick={clip.setText(AnnotatedString(shared)); android.widget.Toast.makeText(ctx,"Copied",android.widget.Toast.LENGTH_SHORT).show()}) {Glyph(R.drawable.ic_copy,Brand,19,"Copy compatibility")}
                    IconButton(onClick={ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {type="text/plain";putExtra(Intent.EXTRA_TEXT,shared)}, "Share compatibility"))}) {Glyph(R.drawable.ic_share,Brand,19,"Share compatibility")}
                }
            }
        }
        if(pending) item{Message(SOON)}
    }
}

@Composable
fun SellerScreen(onBack: () -> Unit, onSend: (String) -> Unit, categories: List<String>) {
    var sellerName by rememberSaveable { mutableStateOf("") }
    var shopName by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(categories.firstOrNull() ?: "Folder / Display / Combo") }
    var model by rememberSaveable { mutableStateOf("") }
    var compatible by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }

    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val leave: () -> Unit = {
        if(listOf(sellerName,shopName,model,compatible,phone).any { it.isNotBlank() }) confirmLeave=true else onBack()
    }
    BackHandler(onBack=leave)
    if(confirmLeave) AlertDialog(onDismissRequest={confirmLeave=false},title={Text("Discard seller update?")},
        text={Text("Your unsent details will be cleared.")},
        confirmButton={TextButton(onClick={confirmLeave=false;onBack()}){Text("Discard")}},
        dismissButton={TextButton(onClick={confirmLeave=false}){Text("Keep editing")}})
    Column(Modifier.fillMaxSize().background(Color.White)) {
        TopBar("Seller Update Hub", "Send model compatibility to Ajay Mobile Shop", leave)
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
                            "Seller Contact: ${phone.ifBlank { "Not provided" }}"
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

        if (BuildConfig.DEBUG) {
            Text("Preview build",color=Muted)
        } else if (!state.updateChecked) {
            Text("Checking for updates…", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand).clickable { onCheck() }.padding(14.dp), contentAlignment = Alignment.Center) {
                Text("Check Now", color = Color.White, fontWeight = FontWeight.Bold)
            }
        } else if (state.checkFailed) {
            Text("Could not check for updates.",color=Muted)
            TextButton(onClick=onCheck) { Text("Try again") }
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
