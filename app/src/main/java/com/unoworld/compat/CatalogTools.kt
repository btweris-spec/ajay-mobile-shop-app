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
private val source = Regex("^\\(([^)]*(?:mobile|shop|tech spare|telecom|spare parts|enterprise|agency|communication|center|itworld|folders)[^)]*)\\)\\s*\\.?\\s*",RegexOption.IGNORE_CASE)
private val codeSpace = Regex("""\b([a-z]{1,3}) +(?=[0-9])""")
private val symbols = Regex("[^a-z0-9]+")

fun cleanSpace(s: String) = s.replace(zeroWidth,"").replace(spaces," ").trim()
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
        "OCA","SIM","UV","LCD","USB" -> it.uppercase(Locale.ROOT)
        else -> it.lowercase(Locale.ROOT).replaceFirstChar { ch -> ch.uppercaseChar() }
    }
}
fun cleanRows(rows: List<String>): List<String> {
    val out = ArrayList<String>()
    var pending = false
    for (raw in rows) {
        val row = cleanSpace(raw)
        if (isTitle(row)) continue
        if (isPending(row)) pending = true else out.add(row)
    }
    if (pending || out.isEmpty()) out.add(SOON)
    return out
}
fun rowText(row: String) = row.replace(serial, "").replace(source,"").trimEnd(' ', '=', '✅')
fun rowCredit(row: String) = source.find(row.replace(serial,""))?.groupValues?.get(1)?.trim()
fun norm(s: String) = s.lowercase(Locale.ROOT).replace(symbols," ").trim()
fun words(q: String) = norm(q).split(" ").filter { it.isNotBlank() }.map {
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
