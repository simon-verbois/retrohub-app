package ovh.verbois.retrohub.ui.sky

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toLocalDateTime
import ovh.verbois.retrohub.emulation.SkyMode
import kotlin.time.Clock
import kotlin.time.Instant

/** The sky of this device's time zone and clock, drawn again every half minute (the sun moves slowly). */
@Composable
fun rememberSkyFrame(mode: SkyMode): SkyFrame {
    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = Clock.System.now()
        }
    }
    return remember(mode, now) { skyFrameAt(mode, now, TimeZone.currentSystemDefault()) }
}

/** The sky at [instant] in [zone], from the zone's reference place, the date and the local time. */
fun skyFrameAt(mode: SkyMode, instant: Instant, zone: TimeZone): SkyFrame {
    val local = instant.toLocalDateTime(zone)
    val offset = zone.offsetAt(instant).totalSeconds / 3600.0
    val hour = local.hour + local.minute / 60.0 + local.second / 3600.0
    return SkyFrame.at(mode, SkyPlaces.forZone(zone.id, offset), offset, local.dayOfYear, hour, instant.toEpochMilliseconds())
}
