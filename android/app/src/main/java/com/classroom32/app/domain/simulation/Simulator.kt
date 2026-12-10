package com.classroom32.app.domain.simulation

import com.classroom32.app.core.common.Ids
import java.time.LocalDate
import kotlin.math.exp

/** Stable pseudo-random numbers. The same inputs always give the same output on every device. */
object Rng {
    fun hash(vararg parts: String): Long {
        var h = -0x340d631b7bdddcdbL // FNV-1a 64-bit offset basis
        val bytes = parts.joinToString("\u001f").toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            h = h xor (b.toLong() and 0xFF)
            h *= 0x100000001b3L
        }
        return h
    }

    /** A number in [0, 1). */
    fun unit(vararg parts: String): Double = (hash(*parts) ushr 11).toDouble() / (1L shl 53).toDouble()
}

data class SimStudent(
    val index: Int,
    val id: String,
    val name: String,
    val avatarId: Int,
    val seed: Long,
    val preparation: Double,
    val consistency: Double,
    val availability: Int
)

/**
 * The 32 fictional classmates. Everything here is derived from fixed seeds. The user's results are never
 * an input, so the simulation cannot be tuned to make the user win or lose.
 */
object Simulator {
    const val VERSION = 1
    const val COUNT = 32

    private val firstNames = listOf(
        "Aarav", "Diya", "Kabir", "Meera", "Rohan", "Isha", "Vihaan", "Anaya", "Arjun", "Saanvi", "Reyansh", "Myra",
        "Ishaan", "Kiara", "Advait", "Navya", "Dev", "Tara", "Krish", "Riya", "Yash", "Pooja", "Neil", "Sana",
        "Varun", "Lakshmi", "Harsh", "Zoya", "Tejas", "Anika", "Rahul", "Nisha"
    )
    private val lastNames = listOf(
        "Sharma", "Nair", "Reddy", "Khan", "Das", "Iyer", "Gill", "Patel", "Menon", "Joshi", "Rao", "Bose", "Kulkarni", "Singh", "Thomas", "Verma"
    )

    val students: List<SimStudent> by lazy {
        (0 until COUNT).map { i ->
            val key = i.toString()
            SimStudent(
                index = i,
                id = Ids.stable("virtual-student", key, VERSION.toString()),
                name = firstNames[i] + " " + lastNames[(i * 5 + 3) % lastNames.size],
                avatarId = i % 8,
                seed = Rng.hash("seed", key),
                preparation = 0.25 + 0.6 * Rng.unit("prep", key),
                consistency = 0.4 + 0.55 * Rng.unit("cons", key),
                availability = 30 + (Rng.unit("avail", key) * 150).toInt()
            )
        }
    }

    /** Minutes this classmate studies on [date]. Zero means absent or no study that day. */
    fun dayMinutes(s: SimStudent, date: LocalDate): Int {
        val weekendFactor = if (date.dayOfWeek.value == 7) 0.7 else 1.0
        val shows = Rng.unit("day", s.id, date.toString(), VERSION.toString()) < s.consistency * weekendFactor
        if (!shows) return 0
        val amount = 0.6 + 0.8 * Rng.unit("amount", s.id, date.toString(), VERSION.toString())
        return (s.availability * amount).toInt()
    }

    /** The classmate's score as a fraction of the maximum, given the minutes they have studied so far. */
    fun examFraction(s: SimStudent, studiedMinutes: Int, assessmentId: String): Double {
        val learned = 1.0 - exp(-studiedMinutes / 1500.0)
        val noise = (Rng.unit("exam", s.id, assessmentId, VERSION.toString()) - 0.5) * 0.16
        return (0.20 + 0.45 * s.preparation + 0.30 * learned + noise).coerceIn(0.0, 1.0)
    }

    /** 1 is the best. Classmates who score strictly higher than the user are ahead of the user. */
    fun rank(userFraction: Double, classmateFractions: List<Double>): Int =
        1 + classmateFractions.count { it > userFraction }
}
