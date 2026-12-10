package app.tuyasync.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ModelTest {
    @Test
    fun `reads the desktop share code`() {
        // Output of screensync.phone_share.share_payload for a saved profile.
        val text = """{"format":"tuyasync-light-profile","version":2,"profile":{"profile_id":"abc","name":"Desk batten",""" +
            """"device_id":"bf1234567890abcdefgh","ip_address":"192.168.1.40","protocol":3.5,"local_key":"0123456789abcdef"}}"""
        assertEquals(
            LightProfile("Desk batten", "bf1234567890abcdefgh", "0123456789abcdef", "192.168.1.40", "3.5"),
            ShareCode.parse(text),
        )
    }

    @Test
    fun `round trips a profile and rejects bad input`() {
        val profile = LightProfile("Batten", "bf00", "0123456789abcdef", "", "3.4")
        assertEquals(profile, ShareCode.parse(profile.toJson().toString()))
        assertFailsWith<IllegalArgumentException> { ShareCode.parse("hello") }
        assertFailsWith<IllegalArgumentException> { ShareCode.parse("""{"format":"other","version":2}""") }
        assertFailsWith<IllegalArgumentException> { LightProfile("x", "bf00", "short") }
    }

    @Test
    fun `parses light state from data points`() {
        val state = LightState.from(mapOf(
            "20" to JsonPrimitive(true), "21" to JsonPrimitive("white"), "22" to JsonPrimitive(640),
            "23" to JsonPrimitive(120), "24" to JsonPrimitive("007803e801f4"),
        ))
        assertEquals(LightState(true, WorkMode.WHITE, 640, 120, Hsv(120, 1000, 500)), state)
    }

    @Test
    fun `clamps writes to the light's ranges`() {
        assertEquals(
            mapOf("21" to JsonPrimitive("white"), "22" to JsonPrimitive(10), "23" to JsonPrimitive(1000)),
            Ds22000.white(0, 4000),
        )
        assertEquals(mapOf("21" to JsonPrimitive("colour"), "24" to JsonPrimitive("016803e8000a")), Ds22000.colour(Hsv(360, 1000, 0)))
    }
}

class QuickControlTest {
    @Test
    fun `plays a scene the way the desktop does`() {
        val writes = Ds22000.playScene(Scenes.BUILTIN[0], 800)
        assertEquals(listOf("20", "21", "25", "21"), writes.map { it.keys.single() })
        assertEquals(JsonPrimitive("colour"), writes[1]["21"])
        assertEquals(JsonPrimitive(Scenes.encode(Scenes.BUILTIN[0], 1, 800)), writes[2]["25"])
        assertEquals(JsonPrimitive("scene"), writes[3]["21"])
    }

    @Test
    fun `hsv converts back to rgb`() {
        assertEquals(Triple(255, 0, 0), Hsv.toRgb(Hsv(0, 1000, 1000)))
        assertEquals(Triple(0, 255, 0), Hsv.toRgb(Hsv(120, 1000, 1000)))
        assertEquals(Triple(255, 255, 255), Hsv.toRgb(Hsv(200, 0, 1000)))
    }

    @Test
    fun `music engine steps colour on beats and follows loudness`() {
        val engine = MusicEngine(listOf(Triple(255, 0, 0), Triple(0, 0, 255)))
        val quiet = ShortArray(512) { (if (it % 2 == 0) 200 else -200).toShort() }
        val loud = ShortArray(512) { (if (it % 2 == 0) 20000 else -20000).toShort() }
        var t = 0L
        repeat(20) { engine.process(quiet, quiet.size, t); t += 50 }
        val hit = engine.process(loud, loud.size, t)
        assert(hit.beat)
        assertEquals(Triple(0, 0, 255), Triple(hit.r, hit.g, hit.b))
        assert(hit.level > 0.5)
        val after = engine.process(quiet, quiet.size, t + 50)
        assert(!after.beat)
    }
}
