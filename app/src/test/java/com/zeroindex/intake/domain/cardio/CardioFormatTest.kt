package com.zeroindex.intake.domain.cardio

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.units.LengthUnit
import org.junit.Test

class CardioFormatTest {
    @Test fun distanceUnitFollowsTheLengthSetting() {
        assertThat(DistanceUnit.from(LengthUnit.CENTIMETRES)).isEqualTo(DistanceUnit.KM)
        assertThat(DistanceUnit.from(LengthUnit.INCHES)).isEqualTo(DistanceUnit.MILES)
    }

    @Test fun runPaceInKmAndMiles() {
        // 5 km in 25:00 is 5:00 per km, and 8:03 per mile.
        assertThat(CardioFormat.paceOrSpeed(CardioType.RUN, 5000.0, 1500, DistanceUnit.KM)).isEqualTo("5:00 /km")
        assertThat(CardioFormat.paceOrSpeed(CardioType.RUN, 5000.0, 1500, DistanceUnit.MILES)).isEqualTo("8:03 /mi")
    }

    @Test fun cyclingIsASpeed() {
        // 20 km in an hour.
        assertThat(CardioFormat.paceOrSpeed(CardioType.CYCLE, 20_000.0, 3600, DistanceUnit.KM)).isEqualTo("20.0 km/h")
        assertThat(CardioFormat.paceOrSpeed(CardioType.CYCLE, 16_093.44, 3600, DistanceUnit.MILES)).isEqualTo("10.0 mph")
    }

    @Test fun swimAndRowUseShortDistances() {
        // 1500 m in 30:00 is 2:00 per 100 m; 2000 m in 8:00 is 2:00 per 500 m.
        assertThat(CardioFormat.paceOrSpeed(CardioType.SWIM, 1500.0, 1800, DistanceUnit.KM)).isEqualTo("2:00 /100 m")
        assertThat(CardioFormat.paceOrSpeed(CardioType.ROW, 2000.0, 480, DistanceUnit.KM)).isEqualTo("2:00 /500 m")
        assertThat(CardioFormat.paceOrSpeed(CardioType.SWIM, 1500.0, 1800, DistanceUnit.MILES)).contains("/100 yd")
    }

    @Test fun noPaceWithoutDistanceOrForTypesWithoutOne() {
        assertThat(CardioFormat.paceOrSpeed(CardioType.RUN, null, 1500, DistanceUnit.KM)).isNull()
        assertThat(CardioFormat.paceOrSpeed(CardioType.RUN, 0.0, 1500, DistanceUnit.KM)).isNull()
        assertThat(CardioFormat.paceOrSpeed(CardioType.RUN, 5000.0, 0, DistanceUnit.KM)).isNull()
        assertThat(CardioFormat.paceOrSpeed(CardioType.ELLIPTICAL, 5000.0, 1500, DistanceUnit.KM)).isNull()
    }

    @Test fun distanceText() {
        assertThat(CardioFormat.distance(5200.0, DistanceUnit.KM)).isEqualTo("5.20 km")
        assertThat(CardioFormat.distance(21_097.5, DistanceUnit.KM)).isEqualTo("21.1 km")
        assertThat(CardioFormat.distance(5000.0, DistanceUnit.MILES)).isEqualTo("3.11 mi")
        assertThat(CardioFormat.distance(null, DistanceUnit.KM)).isNull()
        assertThat(CardioFormat.distance(0.0, DistanceUnit.KM)).isNull()
    }

    @Test fun typedDistanceConvertsToMetres() {
        assertThat(CardioFormat.parseDistance("5", DistanceUnit.KM)).isEqualTo(5000.0)
        assertThat(CardioFormat.parseDistance("5,5", DistanceUnit.KM)).isEqualTo(5500.0)
        assertThat(CardioFormat.parseDistance("3.1", DistanceUnit.MILES)!!).isWithin(0.1).of(4988.97)
        assertThat(CardioFormat.parseDistance("", DistanceUnit.KM)).isNull()
        assertThat(CardioFormat.parseDistance("-2", DistanceUnit.KM)).isNull()
        assertThat(CardioFormat.parseDistance("abc", DistanceUnit.KM)).isNull()
    }

    @Test fun distanceAndElevationRoundTripThroughTheEditFields() {
        val metres = CardioFormat.parseDistance(CardioFormat.distanceInput(5200.0, DistanceUnit.KM), DistanceUnit.KM)
        assertThat(metres).isEqualTo(5200.0)
        assertThat(CardioFormat.distanceInput(5000.0, DistanceUnit.KM)).isEqualTo("5")
        assertThat(CardioFormat.elevationInput(100.0, DistanceUnit.MILES)).isEqualTo("328")
        assertThat(CardioFormat.parseElevation("328", DistanceUnit.MILES)!!).isWithin(0.1).of(99.97)
        assertThat(CardioFormat.elevation(42.0, DistanceUnit.KM)).isEqualTo("42 m")
        assertThat(CardioFormat.elevation(100.0, DistanceUnit.MILES)).isEqualTo("328 ft")
    }

    @Test fun durationText() {
        assertThat(CardioFormat.duration(2520)).isEqualTo("42 min")
        assertThat(CardioFormat.duration(3900)).isEqualTo("1 h 05 min")
        assertThat(CardioFormat.clock(65)).isEqualTo("1:05")
        assertThat(CardioFormat.clock(3725)).isEqualTo("1:02:05")
    }

    @Test fun unknownStoredTypeReadsAsOther() {
        assertThat(CardioType.fromStored("RUN")).isEqualTo(CardioType.RUN)
        assertThat(CardioType.fromStored("KAYAK")).isEqualTo(CardioType.OTHER)
        assertThat(CardioType.fromStored(null)).isEqualTo(CardioType.OTHER)
    }
}
