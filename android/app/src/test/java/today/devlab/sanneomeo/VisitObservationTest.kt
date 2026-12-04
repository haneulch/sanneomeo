package today.devlab.sanneomeo

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisitObservationTest {
    private val target = JSONObject().put("lat", 37.658).put("lng", 126.977)
    private val now = 90_000_000_000L
    private val fix = VisitObservation(37.658, 126.977, 12.0, now, 1234, true, false)

    @Test
    fun preciseFreshGpsWithinRadiusQualifies() {
        assertTrue(fix.validFor(target, now))
        assertTrue(fix.validFor(target, now + 60_000_000_000L))
    }

    @Test
    fun remoteOrUncertainLocationIsRejected() {
        assertFalse(fix.copy(lat = 37.8).validFor(target, now))
        assertFalse(fix.copy(lat = 37.7025, accuracy = 100.0).validFor(target, now))
        assertFalse(fix.copy(accuracy = 100.1).validFor(target, now))
        assertFalse(fix.copy(accuracy = 0.0).validFor(target, now))
        assertFalse(fix.copy(lng = Double.NaN).validFor(target, now))
        assertFalse(fix.validFor(JSONObject(), now))
    }

    @Test
    fun mockNetworkAndOldReadingsAreRejected() {
        assertFalse(fix.copy(mock = true).validFor(target, now))
        assertFalse(fix.copy(gps = false).validFor(target, now))
        assertFalse(fix.validFor(target, now + 60_001_000_000L))
        assertFalse(fix.validFor(target, now - 1))
    }
}
