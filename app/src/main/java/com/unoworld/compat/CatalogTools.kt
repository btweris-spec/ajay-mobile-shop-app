package com.unoworld.compat

import java.util.Locale

const val SOON = "Coming soon"
private val spaces = Regex("[\\s\\u00a0]+")
private val zeroWidth = Regex("[\\u200b-\\u200d\\ufeff]")
private val serial = Regex("^\\d+(?:\\s*\\.\\s*|\\s+)")
private val placeholders = Regex("(?:(?:new|app|add)list|comingsoon(?:list)?|soon|list)", RegexOption.IGNORE_CASE)
private val heading = Regex("(?:universal (?:[a-z ]+ list|power volum[e]? flex)|fingerprint flex list|(?:redmi poco|itel tecno infinix) power flex list)", RegexOption.IGNORE_CASE)
private val onlySource = Regex("\\([^()]+(?:mobile|telecom|spare|shop)[^()]*\\)", RegexOption.IGNORE_CASE)
private val prefixMarks = Regex("^[\\s\\d.:)_#•–—-]+")
private val otherMarks = Regex("[✅✔️.!\\s:_–—-]+")
private val codeSpace = Regex("""\b([a-z]{1,3}) +(?=[0-9])""")
private val symbols = Regex("[^a-z0-9]+")

fun cleanSpace(s: String) = s.replace(zeroWidth,"").replace(spaces," ").trim()
// Also clean cached catalogs from older releases, without removing technical notes.
private val shopWord = Regex("""\b(?:mobiles?|mobail|tel[ei]com|shops?|spares?|agency|unique center|service cent(?:er|re)|communications?|enterprises?|itworld|folders)\b""", RegexOption.IGNORE_CASE)
private val looseShop = Regex("""^[*=\s]*(?:[a-z.]+\s+){1,5}(?:mobiles?|mobail|tel[ei]com|shop)\b(?:\s+service point)?(?:\s*\([^()]*\)|\s+[a-z]+\s*\)|\s+[a-z]+(?=\s+(?:vivo|iqoo|oppo|realme|oneplus|infinix|tecno|samsung|redmi|poco|moto)\b))?(?=\s|$)""", RegexOption.IGNORE_CASE)
private val note = Regex("""\[[^\]]+\]|\([^()]*\)""")
private val edges = Regex("""^[\s=*.:–—-]+|[\s=]+$""")
private val joins = Regex("""(?:✅\s*)?=(?:\s*=)*""")
fun withoutShopLabels(input: String): String {
    val row = cleanSpace(input)
    if (!shopWord.containsMatchIn(row)) return row
    val prefix = serial.find(row)?.value.orEmpty()
    val raw = row.drop(prefix.length)
    val clean = note.replace(raw) { if (shopWord.containsMatchIn(it.value)) " = " else it.value }
        .replace(looseShop,"")
    if (clean == raw) return row
    val body = cleanSpace(clean.replace(edges,"").replace(joins," = "))
    if (body.isEmpty()) return ""
    return if (prefix.isEmpty()) body else prefix.takeWhile { it.isDigit() } + ". " + body
}

fun isPending(s: String): Boolean {
    val t = cleanSpace(s).replace(prefixMarks, "").replace(otherMarks, "")
    return t.isBlank() || placeholders.matches(t) || onlySource.matches(t)
}
private fun isTitle(s: String): Boolean {
    if ('=' in s) return false
    val bare = s.replace("ðŸ”Œ","").replace("ðŸ”˜","").replace("📱","").replace("✅","")
        .replace(prefixMarks,"").trim()
    return heading.matches(bare)
}
fun cleanName(s: String) = if (isPending(s)) SOON else cleanSpace(s).replace(serial,"")
fun title(s: String) = cleanName(s).split(" ").joinToString(" ") {
    when(it.uppercase(Locale.ROOT)){
        "OCA","SIM","UV","LCD","USB","PCB" -> it.uppercase(Locale.ROOT)
        else -> it.lowercase(Locale.ROOT).replaceFirstChar { ch -> ch.uppercaseChar() }
    }
}
fun cleanRows(rows: List<String>): List<String> {
    val out = ArrayList<String>()
    var pending = false
    for (raw in rows) {
        val row = withoutShopLabels(raw)
        if (isTitle(row)) continue
        if (isPending(row)) pending = true else out.add(row)
    }
    if (pending || out.isEmpty()) out.add(SOON)
    return out
}
fun rowText(row: String) = row.replace(serial, "").trimStart(' ', '=').trimEnd(' ', '=', '✅')
fun norm(s: String) = s.lowercase(Locale.ROOT).replace(symbols," ").trim()
// Keep the upstream category key intact in storage. Add the local name only once in the UI and index.
fun partName(raw: String): String {
    val name = cleanName(raw)
    val key = " " + norm(name) + " "
    return if (" charging flex " in key && " pcb " !in key) "$name / PCB" else name
}

private val partAliases = listOf(
    Regex("""\bp c b\b""") to "pcb",
    Regex("""\bcharging patta\b""") to "charging flex",
    Regex("""\b(?:subboard|charging board)\b""") to "sub board",
    Regex("""\bscreen guard\b""") to "glass guard",
    Regex("""\bfinger print\b""") to "fingerprint"
)

fun words(q: String) = partAliases.fold(norm(q)) { query, (alias, term) ->
    query.replace(alias, term)
}.split(" ").filter { it.isNotBlank() }.map {
    when (it) {
        "temple", "templer", "temper" -> "tempered"
        "battrey","batery","batterie" -> "battery"
        "conector","connecter" -> "connector"
        "foler","foldar","folders" -> "folder"
        "oc" -> "oca"
        "glas" -> "glass"
        else -> it
    }
}
fun score(hay: String, terms: List<String>): Int {
    if (terms.isEmpty()) return -1
    if (!terms.all { hay.contains(it) || (it.any(Char::isLetter) && it.any(Char::isDigit) && hay.replace(codeSpace,"$1").contains(it)) }) return -1
    return if (terms.all { " $hay ".contains(" $it ") }) 0 else 1
}
