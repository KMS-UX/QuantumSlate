package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.galaxy.GalacticWire
import org.junit.Test

/** The Galactic Wire: model replies are parsed defensively, and the offline edition always works. */
class GalacticWireTest {

    @Test
    fun `a fenced JSON reply with chatter around it still parses`() {
        val reply = """
            Here is today's edition!
            ```json
            [
              {"desk":"Factions","headline":"Aurelian envoys vanish near Kesser Deep","summary":"Two envoys failed to report. The Order says nothing."},
              {"desk":"Trade","headline":"Stabilizers scarce again","summary":"Prices rose. Queues formed."},
              {"desk":"The Street","headline":"Murals flicker in the slums","summary":"Nobody claims them."},
              {"desk":"Limbo Traffic","headline":"Storm closes the western lanes","summary":"Ships wait."},
              {"desk":"Flux & Science","headline":"An echo of a lost station","summary":"It cannot be reached."}
            ]
            ```
        """.trimIndent()
        val stories = GalacticWire.parse(reply)!!
        assertThat(stories).hasSize(5)
        assertThat(stories.first().desk).isEqualTo("Factions")
    }

    @Test
    fun `prose, broken JSON or too few stories is not an edition`() {
        assertThat(GalacticWire.parse("The galaxy is quiet today.")).isNull()
        assertThat(GalacticWire.parse("[{\"desk\": \"Trade\", \"headline\": ")).isNull()
        assertThat(GalacticWire.parse("""[{"desk":"Trade","headline":"One","summary":"Only one."}]""")).isNull()
    }

    @Test
    fun `stories missing a headline or summary are dropped, and extras are trimmed to five`() {
        val items = (1..7).joinToString(",") { """{"desk":"Trade","headline":"H$it","summary":"S$it"}""" } +
            """,{"desk":"Trade","headline":"","summary":"no headline"}"""
        val stories = GalacticWire.parse("[$items]")!!
        assertThat(stories).hasSize(5)
        assertThat(stories.none { it.headline.isBlank() }).isTrue()
    }

    @Test
    fun `the offline edition covers every desk and is stable for a day but not across days`() {
        val today = GalacticWire.offline(20260914)
        assertThat(today.map { it.desk }).containsExactlyElementsIn(GalacticWire.DESKS).inOrder()
        assertThat(GalacticWire.offline(20260914)).isEqualTo(today)
        val week = (20260914L..20260920L).map { GalacticWire.offline(it) }.toSet()
        assertThat(week.size).isGreaterThan(1)
        assertThat(today.all { it.headline.isNotBlank() && it.summary.length > 40 }).isTrue()
    }

    @Test
    fun `the prompt carries the setting and forbids the real world`() {
        val prompt = GalacticWire.prompt("Monday 14 September")
        assertThat(prompt).contains("Quantum Limbo")
        assertThat(prompt).contains("Emberpact")
        assertThat(prompt).contains("Never mention real-world people")
        assertThat(prompt).contains("ONLY a JSON array")
    }
}
