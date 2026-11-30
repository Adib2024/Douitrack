package my.douitrack.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Runs every block in the fixtures folder (all .txt files) through the parser. */
class FixtureTest {
    private val parser = NotificationParser(ownNames = listOf("ADIB"))

    data class Fixture(val file: String, val index: Int, val fields: Map<String, String>) {
        val name get() = "$file#$index (${fields["text"]?.take(50)})"
    }

    private fun loadFixtures(): List<Fixture> {
        val dir = File(javaClass.classLoader.getResource("fixtures")!!.toURI())
        return dir.listFiles { f -> f.extension == "txt" }!!.sortedBy { it.name }.flatMap { f ->
            f.readText().split(Regex("(?m)^---\\s*$")).mapIndexedNotNull { i, block ->
                val fields = linkedMapOf<String, String>()
                var lastKey: String? = null
                block.lines().forEach { line ->
                    if (line.isBlank() || line.trimStart().startsWith("#")) return@forEach
                    val m = Regex("^([a-z]+):\\s?(.*)$").find(line)
                    if (m != null) {
                        lastKey = m.groupValues[1]; fields[lastKey!!] = m.groupValues[2].trim()
                    } else if (lastKey == "text") {
                        fields["text"] = fields["text"] + "\n" + line.trim()
                    }
                }
                if (fields.isEmpty()) null else Fixture(f.name, i, fields)
            }
        }
    }

    @Test
    fun allFixtures() {
        val fixtures = loadFixtures()
        assertTrue("no fixtures found", fixtures.size > 10)
        val failures = mutableListOf<String>()
        for (fx in fixtures) {
            val f = fx.fields
            val time = LocalDateTime.parse(f["time"] ?: "2026-11-30 12:00", DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                .atZone(NotificationParser.MY_ZONE).toInstant().toEpochMilli()
            val result = parser.parse(Notif(f.getValue("package"), f["title"], f["text"], time))
            val expect = f["expect"] ?: "expense"
            val actual = when (result) {
                is ParseResult.Expense -> "expense"
                is ParseResult.Skipped -> "skipped"
                ParseResult.Sensitive -> "sensitive"
                ParseResult.NotWhitelisted -> "ignored"
            }
            if (actual != expect) {
                failures += "${fx.name}: expected $expect, got $result"; continue
            }
            if (result is ParseResult.Expense) {
                val t = result.txn
                f["amount"]?.let { if (it.toDouble() != t.amount) failures += "${fx.name}: amount ${t.amount} != $it" }
                f["merchant"]?.let { if (it != t.merchant) failures += "${fx.name}: merchant '${t.merchant}' != '$it'" }
                f["category"]?.let { if (it != t.category) failures += "${fx.name}: category '${t.category}' != '$it'" }
                f["source"]?.let { if (it != t.source) failures += "${fx.name}: source '${t.source}' != '$it'" }
            }
        }
        if (failures.isNotEmpty()) fail("${failures.size}/${fixtures.size} fixtures failed:\n" + failures.joinToString("\n"))
        println("${fixtures.size} fixtures passed")
    }
}
