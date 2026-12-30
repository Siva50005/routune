package com.routune.app.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.routune.app.data.weather.HttpText
import com.routune.app.data.weather.OpenMeteoWeather
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.WeatherCondition
import com.routune.app.domain.model.WeatherSample
import com.routune.app.domain.usecase.JourneyWeather
import com.routune.app.domain.usecase.WeatherMoment
import com.routune.app.domain.usecase.WeatherResult
import com.routune.app.domain.usecase.weatherMoments
import com.routune.app.testing.FakeTime
import com.routune.app.testing.MINUTE
import com.routune.app.testing.Recorder
import com.routune.app.testing.T0
import com.routune.app.testing.sampleDetails
import java.io.IOException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WeatherTest {
    private val hour = 60 * MINUTE
    private val here = GeoPoint(13.0, 77.6)

    private fun TestScope.service(http: HttpText) =
        OpenMeteoWeather(http, FakeTime(testScheduler), StandardTestDispatcher(testScheduler))

    private fun answer(vararg temperatures: String) = """{"latitude":13.0,"longitude":77.6,"hourly_units":{"time":"unixtime"},
        "hourly":{"time":[${temperatures.indices.joinToString { "${T0 / 1000 + it * 3600}" }}],
        "temperature_2m":[${temperatures.joinToString()}],"precipitation":[${temperatures.joinToString { "0.4" }}],
        "weather_code":[${temperatures.joinToString { "61" }}],"wind_speed_10m":[${temperatures.joinToString { "7.5" }}],
        "is_day":[${temperatures.joinToString { "1" }}]}}"""

    @Test
    fun `only rough places and the hours are asked for`() {
        val details = sampleDetails()
        val long = details.copy(points = details.points.mapIndexed { i, it -> it.copy(timeMs = T0 + i * 5 * MINUTE) })
        val moments = weatherMoments(long)
        assertThat(moments.size).isIn(2..6)
        moments.forEach {
            assertThat(it.timeMs % hour).isEqualTo(0)
            assertThat(it.place.latitude * 10 % 1).isWithin(1e-6).of(0.0)
            assertThat(it.place).isEqualTo(GeoPoint(13.0, 77.6))
        }
        // Twenty minutes need no more than one or two.
        assertThat(weatherMoments(details).size).isIn(1..2)
    }

    @Test
    fun `the address holds rounded places and days, and nothing else about the user`() {
        val moments = listOf(WeatherMoment(here, T0), WeatherMoment(GeoPoint(12.9, 77.7), T0 + hour))
        assertThat(OpenMeteoWeather.address(moments, T0 + hour)).isEqualTo(
            "https://api.open-meteo.com/v1/forecast?latitude=13.0,12.9&longitude=77.6,77.7" +
                "&start_date=2026-01-10&end_date=2026-01-10" +
                "&hourly=temperature_2m,precipitation,weather_code,wind_speed_10m,is_day&timeformat=unixtime&timezone=GMT",
        )
        assertThat(OpenMeteoWeather.address(moments, T0 + 90 * 24 * hour))
            .startsWith("https://archive-api.open-meteo.com/v1/archive?")
    }

    @Test
    fun `one place and several places are both understood`() = runTest {
        val one = service { answer("24.6", "25.1") }.weather(listOf(WeatherMoment(here, T0 + hour)))!!.single()
        assertThat(one).isEqualTo(WeatherSample(T0 + hour, 25.1, WeatherCondition.RAIN, true, 0.4, 7.5))

        val several = service { "[${answer("24.6", "25.1")},${answer("20.0", "19.0")}]" }
            .weather(listOf(WeatherMoment(here, T0), WeatherMoment(here, T0 + hour)))!!
        assertThat(several.map { it.temperatureC }).containsExactly(24.6, 19.0).inOrder()
    }

    @Test
    fun `an hour without a reading is left out, not made up`() = runTest {
        val moments = listOf(WeatherMoment(here, T0), WeatherMoment(here, T0 + 5 * hour))
        assertThat(service { "[${answer("null")},${answer("20.0")}]" }.weather(moments)).isEmpty()
    }

    @Test
    fun `no connection and strange answers give nothing`() = runTest {
        val moments = listOf(WeatherMoment(here, T0))
        assertThat(service { throw IOException("offline") }.weather(moments)).isNull()
        listOf("<html>", """{"error":true,"reason":"Daily API request limit exceeded."}""", "", "[]", "3").forEach {
            assertThat(service { _ -> it }.weather(moments).orEmpty()).isEmpty()
        }
    }

    @Test
    fun `weather is asked for once, and only when the user turned it on`() = runTest {
        val recorder = Recorder(this)
        val id = recorder.repository.create(T0, "UTC").id
        sampleDetails().points.forEach { recorder.repository.addPoint(id, it, 10.0) }
        recorder.repository.finish(id, T0 + 20 * MINUTE)
        var asked = 0
        var isOnline = false
        val weather = JourneyWeather(recorder.repository, recorder.settings, service { asked++; if (isOnline) answer("24.6", "25.1") else throw IOException() })
        suspend fun fetch() = weather.fetch(recorder.repository.details(id)!!)

        assertThat(fetch()).isEqualTo(WeatherResult.NOT_ASKED)
        assertThat(asked).isEqualTo(0)
        recorder.settings.update { it.copy(weatherEnabled = true) }
        assertThat(fetch()).isEqualTo(WeatherResult.UNAVAILABLE)
        isOnline = true
        assertThat(fetch()).isEqualTo(WeatherResult.SAVED)
        assertThat(recorder.repository.details(id)!!.weather.first().temperatureC).isEqualTo(24.6)
        assertThat(fetch()).isEqualTo(WeatherResult.NOT_ASKED)
        assertThat(asked).isEqualTo(2)

        // Deleting the journey takes its weather with it, also when the weather arrives late.
        recorder.repository.delete(id)
        recorder.repository.saveWeather(id, listOf(WeatherSample(T0, 1.0, null, true, null, null)))
        assertThat(recorder.database.journeyDao().weather(id)).isEmpty()
        recorder.database.close()
    }

    @Test
    fun `codes become conditions, and unknown codes stay unknown`() {
        assertThat(WeatherCondition.ofCode(0)).isEqualTo(WeatherCondition.CLEAR)
        assertThat(WeatherCondition.ofCode(75)).isEqualTo(WeatherCondition.SNOW)
        assertThat(WeatherCondition.ofCode(95)).isEqualTo(WeatherCondition.THUNDERSTORM)
        assertThat(WeatherCondition.ofCode(42)).isNull()
    }
}
