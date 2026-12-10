package com.classroom32.app

import com.classroom32.app.core.security.ExportCrypto
import com.classroom32.app.domain.school.Attendance
import com.classroom32.app.domain.school.BusyTime
import com.classroom32.app.domain.simulation.Rng
import com.classroom32.app.domain.simulation.Simulator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SchoolTest {
    private val day = LocalDate.of(2026, 12, 14)

    @Test
    fun thereAreExactly32DistinctClassmates() {
        assertEquals(32, Simulator.students.size)
        assertEquals(32, Simulator.students.map { it.id }.toSet().size)
        assertEquals(32, Simulator.students.map { it.name }.toSet().size)
    }

    @Test
    fun simulationReplaysIdentically() {
        val a = Simulator.students.map { Simulator.dayMinutes(it, day) }
        val b = Simulator.students.map { Simulator.dayMinutes(it, day) }
        assertEquals(a, b)
        val x = Simulator.students.map { Simulator.examFraction(it, 900, "assessment-1") }
        val y = Simulator.students.map { Simulator.examFraction(it, 900, "assessment-1") }
        assertEquals(x, y)
        assertEquals(Rng.hash("a", "b"), Rng.hash("a", "b"))
        assertNotEquals(Rng.hash("a", "b"), Rng.hash("b", "a"))
    }

    @Test
    fun scoresStayBetweenZeroAndOneAndImproveWithStudy() {
        val s = Simulator.students.first()
        val low = Simulator.examFraction(s, 0, "x")
        val high = Simulator.examFraction(s, 6000, "x")
        assertTrue(low in 0.0..1.0)
        assertTrue(high in 0.0..1.0)
        assertTrue(high >= low)
    }

    @Test
    fun classmatesAreSometimesAbsentAndSometimesPresent() {
        val present = (0 until 30).sumOf { d -> Simulator.students.count { Simulator.dayMinutes(it, day.plusDays(d.toLong())) > 0 } }
        assertTrue(present > 0)
        assertTrue(present < 30 * 32)
    }

    @Test
    fun rankIsOnePlusTheNumberOfClassmatesStrictlyAhead() {
        assertEquals(1, Simulator.rank(0.9, listOf(0.5, 0.6, 0.9)))
        assertEquals(3, Simulator.rank(0.5, listOf(0.6, 0.7, 0.4)))
        assertEquals(1, Simulator.rank(0.5, emptyList()))
    }

    @Test
    fun attendanceStreakAndPercent() {
        val days = setOf(day, day.minusDays(1), day.minusDays(2), day.minusDays(5))
        assertEquals(3, Attendance.streak(days, day))
        assertEquals(2, Attendance.streak(days - day, day)) // today not marked yet: the streak ends yesterday
        assertEquals(0, Attendance.streak(emptySet(), day))
        assertEquals(4.0 / 6.0, Attendance.percent(days, day.minusDays(5), day)!!, 0.0001)
        assertNull(Attendance.percent(days, day.plusDays(2), day))
    }

    @Test
    fun attendanceRoundTripsAndIgnoresGarbage() {
        val days = setOf(day, day.minusDays(1))
        assertEquals(days, Attendance.parse(Attendance.serialize(days)))
        assertEquals(setOf(day), Attendance.parse("nonsense,${day},,2026-99-99"))
    }

    @Test
    fun busyTimeRoundTripsAndRejectsBadValues() {
        val m = mapOf(1 to 120, 3 to 60)
        assertEquals(m, BusyTime.parse(BusyTime.serialize(m)))
        assertEquals(mapOf(2 to 30), BusyTime.parse("9:30,2:30,x:5,3:-10"))
        assertEquals("", BusyTime.serialize(mapOf(1 to 0)))
    }

    @Test
    fun exportEncryptionRoundTripsAndRejectsWrongPassphraseOrTampering() {
        val plain = "{\"hello\":\"world\"}".toByteArray()
        val enc = ExportCrypto.encrypt(plain, "correct horse".toCharArray())
        assertArrayEquals(plain, ExportCrypto.decrypt(enc, "correct horse".toCharArray()))
        assertNull(ExportCrypto.decrypt(enc, "wrong passphrase".toCharArray()))
        val tampered = enc.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertNull(ExportCrypto.decrypt(tampered, "correct horse".toCharArray()))
        assertNull(ExportCrypto.decrypt(ByteArray(10), "correct horse".toCharArray()))
        assertTrue(String(enc, 0, 5, Charsets.US_ASCII) == "C32E1")
    }
}
