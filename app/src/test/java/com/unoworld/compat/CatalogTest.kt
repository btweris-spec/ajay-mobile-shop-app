package com.unoworld.compat

import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class CatalogTest {
    @Test fun pending() {
        val gaps = listOf("", " ", "App List", "New List", "58.", "58", "58. ✅", "58. coming soon list","10.(Example telecom City) ✅")
        assertEquals(listOf(SOON), cleanRows(gaps))
        assertEquals(listOf(SOON), cleanRows(emptyList()))
        assertEquals(listOf(SOON), cleanRows(listOf("📱 Universal Combo List 📱")))
        assertEquals(listOf("58. Vivo Y20", SOON), cleanRows(gaps+"58. Vivo Y20"))
        assertEquals("Vivo Y20",rowText("58. Vivo Y20 ✅"))
        assertEquals("(OLED ONLY) Vivo Y20",rowText("58. (OLED ONLY) Vivo Y20 ✅"))
        assertEquals("Fingerprint Flex", title("15. FINGERPRINT FLEX"))
    }
    @Test fun removeShopLabels() {
        val examples = mapOf(
            "1. (Example Mobile City) Vivo Y20 = Vivo Y20G ✅" to "1. Vivo Y20 = Vivo Y20G ✅",
            "2. = Example Telicom City) Vivo Y19e = Vivo Y04" to "2. Vivo Y19e = Vivo Y04",
            "3. * Example Mobile (City) Realme C25 = Realme C25s" to "3. Realme C25 = Realme C25s",
            "4. Samsung A16 = (Example Communication) Samsung M16" to "4. Samsung A16 = Samsung M16",
            "5. [Example Mobile (City)] Moto G24 (India)" to "5. Moto G24 (India)",
            "6. (OLED ONLY) Vivo S1 = Vivo S2 (Curved)" to "6. (OLED ONLY) Vivo S1 = Vivo S2 (Curved)"
        )
        examples.forEach { (input,output) -> assertEquals(listOf(output),cleanRows(listOf(input))) }
        assertEquals(listOf(SOON),cleanRows(listOf("7. Example Mobile service point")))
    }
    @Test fun partNames() {
        val flex = partName("14. MAIN FLEX / CHARGING FLEX")
        assertEquals("Main Flex / Charging Flex / PCB", title(flex))
        assertEquals(flex, partName(flex))
        val board = partName("9. CHARGING SUB BOARD")
        for (query in listOf("pcb", "P.C.B.", "charging pcb", "charging patta", "main flex")) {
            assertTrue(score(norm(flex),words(query)) >= 0)
            assertTrue(score(norm(board),words(query)) < 0)
        }
        assertTrue(score(norm("$flex Realme 14x 5G"),words("14x pcb")) >= 0)
        assertTrue(score(norm(board),words("charging board")) >= 0)
        assertTrue(score(norm(board),words("subboard")) >= 0)
        assertTrue(score(norm("Tempered / Glass Guard"),words("screen guard")) >= 0)
        assertTrue(score(norm("Fingerprint Flex"),words("finger print")) >= 0)
    }
    @Test fun backNavigation() {
        assertEquals(BackAction.COLLAPSE,backAction("models","Vivo",true))
        for (screen in listOf("models","brands","search")) assertEquals(BackAction.CLEAR,backAction(screen,"y20",false))
        assertEquals(BackAction.BRANDS,backAction("models","",false))
        for (screen in listOf("brands","search","seller","update")) assertEquals(BackAction.HOME,backAction(screen,"",false))
        assertEquals(BackAction.EXIT,backAction("home","",false))
    }
    @Test fun liveRevisions() {
        assertTrue(needsCatalog(0,14))
        assertTrue(needsCatalog(14,15))
        assertFalse(needsCatalog(15,15))
        assertFalse(needsCatalog(15,14))
    }
    @Test fun catalog() {
        val seed=File("src/main/assets/catalog.json").readText()
        val catalog = Json {ignoreUnknownKeys=true}.decodeFromString<Catalog>(seed)
        assertEquals(15,catalog.categories.size)
        val brands = catalog.categories.flatMap{it.brands}
        assertEquals(104,brands.size)
        assertEquals(2186,brands.sumOf{it.count})
        for (model in listOf("Samsung A107", "Oppo Reno 16C 5G", "Realme Narzo N63", "Moto G06 Power")) {
            assertTrue(brands.any { it.models.any { row -> model in row } })
        }
        assertTrue(brands.any { b -> b.models.any { "Vivo Y300 5G = Vivo Y200e 5G = Vivo T3 5G" in it } })
        assertFalse(brands.any { b -> b.models.any { "OnePlus Noed 6" in it } })
        assertEquals(16,brands.count{it.count==0})
        assertTrue(brands.any { it.models.any { row -> row.contains("BN6D 5520 mAh = Redmi Note 15 5G = Poco M8 5G") } })
        assertTrue(brands.any { it.models.any { row -> row.contains("BA51 5500 mAh = Vivo V40e 5G = Vivo Y400 Pro 5G") } })
        assertTrue(brands.any { it.models.any { row -> row.contains("BN5Q 5000 mAh = Redmi 13C 5G = Poco M6 5G = Poco C65") } })
        assertTrue(brands.any { it.models.any { row -> row.contains("BA90 6500 mAh = Vivo Y300i 5G = Iqoo Z10x 5G") } })
        val shop = Regex("""\b(?:mobile|mobail|tel[ei]com|shop|spare|agency|communication|enterprise|itworld|folders)\b""", RegexOption.IGNORE_CASE)
        brands.forEach { b ->
            assertFalse(b.models.any { shop.containsMatchIn(it) })
            assertEquals(b.models,cleanRows(b.models))
            assertTrue(b.models.count{it==SOON}<=1)
            assertTrue(b.models.filter{it!=SOON}.all{rowText(it).isNotBlank()})
        }
        assertTrue(score(norm("Vivo Y20 folder"),words("y20 foldar"))>=0)
        assertTrue(score(norm("Vivo Y20 folder"),words("y21 folder"))<0)
        assertTrue(score(norm("Vivo Y32 4G folder"),words("24 folder"))<0)
        assertTrue(score(norm("Vivo Y20 folder"),words("y20"))<score(norm("Vivo Y200 folder"),words("y20")))
    }
}
