package xyz.stignarnia.uiBase.utilities.extensions

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import xyz.stignarnia.uiModel.Episode
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

class EpisodeExtensionsTest {
  private val dateFormat = DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy, h:mm a", Locale.ENGLISH)
  private val airTimeFormat = DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy, HH:mm", Locale.ENGLISH)

  @Test
  fun `Should print an episode with an air time using the air time format`() {
    withZone("Europe/Bucharest") {
      val episode = Episode.EMPTY.copy(firstAired = ZonedDateTime.parse("2026-11-07T15:00Z"), hasAirTime = true)

      assertThat(episode.formatAirDate(dateFormat, airTimeFormat)).isEqualTo("Saturday, 07 Nov 2026, 17:00")
    }
  }

  @Test
  fun `Should print an episode that only has a date using the date format`() {
    withZone("Europe/Bucharest") {
      val episode = Episode.EMPTY.copy(firstAired = ZonedDateTime.parse("2026-11-08T00:00Z"), hasAirTime = false)

      assertThat(episode.formatAirDate(dateFormat, airTimeFormat)).isEqualTo("Sunday, 08 Nov 2026, 2:00 AM")
    }
  }

  @Test
  fun `Should fall back to the date format when there is no air time format`() {
    withZone("UTC") {
      val episode = Episode.EMPTY.copy(firstAired = ZonedDateTime.parse("2026-11-07T15:00Z"), hasAirTime = true)

      assertThat(episode.formatAirDate(dateFormat, null)).isEqualTo("Saturday, 07 Nov 2026, 3:00 PM")
    }
  }

  @Test
  fun `Should print nothing for an unknown air date`() {
    assertThat(Episode.EMPTY.formatAirDate(dateFormat, airTimeFormat)).isNull()
  }

  private fun withZone(
    id: String,
    block: () -> Unit,
  ) {
    val previous = TimeZone.getDefault()
    TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of(id)))
    try {
      block()
    } finally {
      TimeZone.setDefault(previous)
    }
  }
}
