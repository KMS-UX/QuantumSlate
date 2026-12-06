package com.quantumslate.dashboard.data.galaxy

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import kotlin.random.Random

/** One story from the Galactic Wire. Fiction, clearly labelled as such wherever it is shown. */
data class GalaxyStory(
    @SerializedName("desk") val desk: String,
    @SerializedName("headline") val headline: String,
    @SerializedName("summary") val summary: String
)

/**
 * The Galactic Wire: a daily edition of five fictional news stories from inside the Quantum Effect
 * universe. The setting comes from the Quantum Effect game's own design bible and faction data
 * (a melancholic cyberpunk multiverse, the Quantum Limbo, its storms and corruption, seven
 * factions), so the fiction stays consistent with the game rather than inventing a new canon.
 */
object GalacticWire {

    const val STORY_COUNT = 5

    val DESKS = listOf("Factions", "Limbo Traffic", "Trade", "Flux & Science", "The Street")

    /** What a model is told about the world. Paraphrased from QE_DESIGN_BIBLE.md and data/factions.lua. */
    private const val SETTING = """
Setting: the Quantum Effect universe. A multiverse that is a graveyard of what-ifs: parallel worlds are distant yet familiar, and "what is done, is done". Tone: melancholic cyberpunk meets interstellar sci-fi; the macro is awe-inspiring but tragic, the micro gritty, free and unforgiving.
Starships cross the Quantum Limbo, an interdimensional sea, between hubs: planets, slums and faction headquarters. Quantum storms (flux) cause Quantum Corruption, a slow degradation of bodies and machines that needs stabilizers. People augment their bodies; pushing implants past their limits is called quantumizing. Magic is protocols run on compute; ideology is the only divine force.
Factions: the Aurelian Order (galactic theocracy preserving ancient knowledge, Renaissance style); the Synthic Faith; the Eclipse Syndicate (rebellious, contemptuous of enforcers, loyal to friends); Ironward (militarised industrial union, output and security); the Merchant Guild (licences who may sell and where, asks no questions a licence answered); the Emberpact (keep the roads and waypoint fires, carry the stranded in); Technopunks (street gangs with the best black-market prices and every rumour); Vagabonds (bounty hunters and mercenaries who would rather be nobody's puppet).
"""

    fun prompt(dateLabel: String): String = buildString {
        appendLine("Write today's edition ($dateLabel) of the Galactic Wire, a news bulletin that exists inside a fictional universe.")
        appendLine(SETTING.trim())
        appendLine()
        appendLine(
            "Write exactly $STORY_COUNT stories, one from each desk: ${DESKS.joinToString()}. Each headline at most 12 words; " +
                "each summary 2 or 3 sentences, at most 60 words. Invent people, ships and places freely, but stay true to the setting " +
                "and its tone. Never mention real-world people, companies, countries or events."
        )
        append("Reply with ONLY a JSON array, no prose and no code fences: [{\"desk\":\"...\",\"headline\":\"...\",\"summary\":\"...\"}]")
    }

    /**
     * Stories from a model's reply, or null when it is not a usable edition. Models wrap JSON in
     * fences or chatter despite instructions, so the array is cut out rather than parsed whole.
     */
    fun parse(reply: String): List<GalaxyStory>? {
        val start = reply.indexOf('[')
        val end = reply.lastIndexOf(']')
        if (start < 0 || end <= start) return null
        val stories = runCatching {
            Gson().fromJson<List<GalaxyStory?>>(reply.substring(start, end + 1), object : TypeToken<List<GalaxyStory?>>() {}.type)
        }.getOrNull()?.filterNotNull()
            ?.filter { !it.headline.isNullOrBlank() && !it.summary.isNullOrBlank() }
            ?.map { GalaxyStory(it.desk.orEmpty().ifBlank { "Wire" }.take(24), it.headline.trim().take(120), it.summary.trim().take(500)) }
            ?: return null
        return stories.takeIf { it.size >= 3 }?.take(STORY_COUNT)
    }

    /**
     * A full edition with no model: stories assembled from setting-true templates, chosen by the
     * date so each day's offline edition is different but stable for the whole day.
     */
    fun offline(daySeed: Long): List<GalaxyStory> {
        val rng = Random(daySeed)
        fun <T> List<T>.pick() = this[rng.nextInt(size)]
        val factions = listOf("Aurelian Order", "Eclipse Syndicate", "Ironward", "Merchant Guild", "Emberpact", "Synthic Faith")
        val ships = listOf("Lantern of Second Chances", "Quiet Ledger", "Ashgrove Runner", "Saint Ofelia", "Hollow Meridian", "Last Kind Word")
        val hubs = listOf("Kesser Deep", "the Veil Slums", "Port Anselm", "Cinder Reach", "Tessaly Drift", "Glasswater Station")
        val names = listOf("Maro Vetch", "Ilse Quarrow", "Tobiah Rende", "Sunniva Kael", "Oren Halloway", "Petra Duskwind")

        val (a, b) = factions.shuffled(rng).let { it[0] to it[1] }
        // Every story gets its own place: an edition set entirely in one market reads as a glitch.
        val places = hubs.shuffled(rng)
        val ship = ships.pick(); val who = names.pick()
        val pct = 12 + rng.nextInt(60)
        val hours = 6 + rng.nextInt(40)

        val factionDesk = listOf(
            GalaxyStory("Factions", "$a and $b sign a truce nobody expects to last",
                "Envoys met aboard a neutral hulk above ${places[0]} and agreed to stand down their patrols for one lunar cycle. Dockhands are already taking bets on who breaks it first. Both sides called the accord \"a matter of record, not of trust.\""),
            GalaxyStory("Factions", "$a closes its archives in ${places[0]} after a quiet schism",
                "Doors that stood open for three generations were sealed at dawn. A statement blamed \"unstable readings\"; former clerks say the argument was over who may read, not what was written."),
        )
        val limboDesk = listOf(
            GalaxyStory("Limbo Traffic", "Flux storm strands $hours ships on the lanes to ${places[1]}",
                "The Emberpact has lit emergency waypoint fires along the route and is towing the worst-hit vessels in. Captains report instruments reading worlds that are not there. Travel advisories hold until the storm burns out."),
            GalaxyStory("Limbo Traffic", "The $ship returns from the Limbo two days late and one crew member short",
                "Harbour logs list the missing hand as \"transferred\". The rest of the crew will not say where to. Insurers have opened an inquiry; the captain has opened a bar tab."),
        )
        val tradeDesk = listOf(
            GalaxyStory("Trade", "Stabilizer prices jump $pct% at the Ninefold Market",
                "The Merchant Guild blames storm season; Technopunk stalls blame the Guild. Either way, anyone carrying corruption paid more this week to stay themselves. Black-market stock is rumoured to be arriving by sundown."),
            GalaxyStory("Trade", "Ironward yards in ${places[2]} post record output and a record queue of injuries",
                "The union's ledgers show a banner quarter for hull plating. The infirmary's ledgers, pinned to the yard gate overnight by persons unknown, show the cost."),
        )
        val scienceDesk = listOf(
            GalaxyStory("Flux & Science", "Researchers map a parallel ${places[3]} where the war never happened",
                "Long-range sensors caught a stable echo of the station, lights on and harbour full. The team stresses it cannot be reached and should not be mourned. Visitors to the observatory have been asked to stop leaving flowers."),
            GalaxyStory("Flux & Science", "New study: quantumizing twice in a day doubles corruption risk",
                "Surgeons at ${places[3]} followed augmented couriers for a season and found the drain adds up faster than the thrill wears off. The Vagabonds' guild called the findings \"old news with better charts\"."),
        )
        val streetDesk = listOf(
            GalaxyStory("The Street", "$who, the mechanic who fixes for free, is missing in ${places[4]}",
                "Neighbours say $who left the shop open and the kettle warm. Technopunk crews have put the word out on every channel. \"Somebody owes that mechanic a hand,\" said one. \"Most of us owe two.\""),
            GalaxyStory("The Street", "Glitch murals appear overnight across ${places[4]}",
                "The paintings flicker between two versions of the same street, one of them burning. No crew has claimed them. Ironward cleaners have been told to leave them alone \"until someone decides what they mean\"."),
        )
        return listOf(factionDesk.pick(), limboDesk.pick(), tradeDesk.pick(), scienceDesk.pick(), streetDesk.pick())
    }
}
