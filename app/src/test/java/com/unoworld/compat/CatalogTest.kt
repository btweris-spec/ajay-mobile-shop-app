package com.unoworld.compat

import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class CatalogTest {
    @Test fun pending() {
        val gaps = listOf("", " ", "App List", "New List", "58.", "58", "58. ✅", "58. coming soon list","10.(Rajaram telecom Raipur) ✅")
        assertEquals(listOf(SOON), cleanRows(gaps))
        assertEquals(listOf(SOON), cleanRows(emptyList()))
        assertEquals(listOf(SOON), cleanRows(listOf("📱 Universal Combo List 📱")))
        assertEquals(listOf("58. Vivo Y20", SOON), cleanRows(gaps+"58. Vivo Y20"))
        assertEquals("Vivo Y20",rowText("58. Vivo Y20 ✅"))
        assertEquals("(OLED ONLY) Vivo Y20",rowText("58. (OLED ONLY) Vivo Y20 ✅"))
        assertEquals("Fingerprint Flex", title("15. FINGERPRINT FLEX"))
    }
    @Test fun catalog() {
        val seed=File("src/main/assets/catalog.json").readText()
        val catalog = Json {ignoreUnknownKeys=true}.decodeFromString<Catalog>(seed)
        assertEquals(15,catalog.categories.size)
        val brands = catalog.categories.flatMap{it.brands}
        assertEquals(103,brands.size)
        assertEquals(2166,brands.sumOf{it.count})
        assertEquals(17,brands.count{it.count==0})
        assertTrue(brands.any { it.models.any { row -> row.contains("BN6D 5520 mAh = Redmi Note 15 5G = Poco M8 5G") } })
        assertTrue(brands.any { it.models.any { row -> row.contains("BA51 5500 mAh = Vivo V40e 5G = Vivo Y400 Pro 5G") } })
        assertTrue(brands.any { it.models.any { row -> row.contains("BN5Q 5000 mAh = Redmi 13C 5G = Poco M6 5G = Poco C65") } })
        brands.forEach { b ->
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
