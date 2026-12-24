package com.lito.a5launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryDecoderTest {
    @Test
    fun coreTelemetryIsDecodedByProductionCode() {
        val bytes = ByteArray(23)
        put16(bytes, 5, 420)
        put16(bytes, 9, 73)
        put16(bytes, 11, 120)
        put16(bytes, 13, 3_200)
        put16(bytes, 15, 45)
        put16(bytes, 17, 225)
        bytes[20] = 0x03
        bytes[21] = 0x5B
        bytes[22] = 0x60

        val result = requireNotNull(TelemetryDecoder.decodeCore(bytes))

        assertEquals(120, result.speed)
        assertEquals(73, result.averageSpeed)
        assertEquals(3_200, result.rpm)
        assertEquals(45, result.fuelLitres)
        assertEquals(420, result.unverifiedDistanceKm)
        assertEquals(220_000, result.odometerKm)
        assertEquals(22.5, result.outsideTemperatureCelsius, .001)
    }

    @Test
    fun negativeTemperatureUsesSignedCanValue() {
        val bytes = ByteArray(20)
        put16(bytes, 17, 0xFFCA)

        assertEquals(
            -5.4,
            requireNotNull(TelemetryDecoder.decodeCore(bytes)).outsideTemperatureCelsius,
            .001,
        )
    }

    @Test
    fun shortCoreFramesAreRejected() {
        assertNull(TelemetryDecoder.decodeCore(ByteArray(19)))
    }

    @Test
    fun implausibleCoreSpeedFramesAreRejectedBeforeTheyReachStatistics() {
        val bytes = ByteArray(23)
        put16(bytes, 11, 655)
        put16(bytes, 13, 1_900)
        put16(bytes, 15, 40)

        assertNull(TelemetryDecoder.decodeCore(bytes))
    }

    @Test
    fun maximumPlausibleCoreSpeedIsAcceptedAndTheNextValueIsRejected() {
        val bytes = ByteArray(23)
        put16(bytes, 11, A5_MANUFACTURER_MAX_SPEED_KMH)

        assertEquals(
            A5_MANUFACTURER_MAX_SPEED_KMH,
            requireNotNull(TelemetryDecoder.decodeCore(bytes)).speed,
        )

        put16(bytes, 11, A5_MANUFACTURER_MAX_SPEED_KMH + 1)
        assertNull(TelemetryDecoder.decodeCore(bytes))
    }

    @Test
    fun doorsAndBonnetAreDecodedByProductionCode() {
        val bytes = ByteArray(6)
        bytes[5] = 0x28

        val doors = requireNotNull(TelemetryDecoder.decodeDoors(bytes))

        assertTrue(doors.driverOpen)
        assertFalse(doors.passengerOpen)
        assertFalse(doors.rearLeftOpen)
        assertFalse(doors.rearRightOpen)
        assertTrue(doors.hoodOpen)
        assertFalse(doors.trunkOpen)
    }

    @Test
    fun trunkUsesItsOwnDocumentedBit() {
        val bytes = ByteArray(6)
        bytes[5] = 0x04

        val doors = requireNotNull(TelemetryDecoder.decodeDoors(bytes))

        assertFalse(doors.hoodOpen)
        assertTrue(doors.trunkOpen)
    }

    @Test
    fun manualGearEstimatorUsesAudiA5Ratios() {
        val cases = listOf(
            Triple("1", 12, 1_380),
            Triple("2", 30, 1_830),
            Triple("3", 50, 1_925),
            Triple("4", 60, 1_740),
            Triple("5", 80, 1_840),
            Triple("6", 100, 1_820),
        )

        cases.forEach { (expected, speed, rpm) ->
            val estimator = ManualGearEstimator()
            estimator.update(4, speed, rpm)
            assertEquals(expected, estimator.update(4, speed, rpm))
        }
    }

    @Test
    fun manualGearEstimatorDetectsSecondAtOneThousandRpm() {
        val estimator = ManualGearEstimator()

        assertEquals("N", estimator.update(4, 16, 1_000))
        assertEquals("2", estimator.update(4, 16, 1_000))
    }

    @Test
    fun manualGearEstimatorKeepsReliableReverseAndNeutralModes() {
        val estimator = ManualGearEstimator()

        assertEquals("R", estimator.update(2, 0, 0))
        assertEquals("N", estimator.update(3, 0, 0))
    }

    @Test
    fun manualGearEstimatorRejectsTransientAndClutchSamples() {
        val estimator = ManualGearEstimator()
        estimator.update(4, 50, 1_925)
        assertEquals("3", estimator.update(4, 50, 1_925))

        assertEquals("3", estimator.update(4, 30, 1_830))
        assertEquals("3", estimator.update(4, 50, 1_925))

        assertEquals("N", estimator.update(4, 50, 899))
    }

    @Test
    fun gearCoordinatorCountsEachDrivingFrameOnce() {
        val coordinator = GearTelemetryCoordinator()
        val secondGearFrame = DrivingSample(speed = 30, rpm = 1_830, rawGearType = 4)

        assertEquals("N", coordinator.update(secondGearFrame))
        assertEquals("2", coordinator.update(secondGearFrame))
    }

    @Test
    fun manualGearEstimatorRejectsOutOfToleranceSamples() {
        val estimator = ManualGearEstimator()
        estimator.update(4, 50, 1_925)
        assertEquals("3", estimator.update(4, 50, 1_925))

        repeat(3) {
            assertEquals("3", estimator.update(4, 50, 4_000))
        }
        assertEquals("N", estimator.update(4, 50, 4_000))
    }

    @Test
    fun manualGearEstimatorShowsFirstWhileCreepingForward() {
        val estimator = ManualGearEstimator()

        assertEquals("N", estimator.update(4, 2, 900))
        assertEquals("1", estimator.update(4, 2, 900))
        assertEquals("1", estimator.update(4, 6, 950))
    }

    @Test
    fun manualGearEstimatorHonoursCreepBoundaries() {
        val minimum = ManualGearEstimator()
        assertEquals("N", minimum.update(4, 1, 900))
        assertEquals("1", minimum.update(4, 1, 900))

        val maximum = ManualGearEstimator()
        assertEquals("N", maximum.update(4, 10, 900))
        assertEquals("1", maximum.update(4, 10, 900))

        val belowMinimumRpm = ManualGearEstimator()
        repeat(4) {
            assertEquals("N", belowMinimumRpm.update(4, 2, 899))
        }
    }

    @Test
    fun manualGearEstimatorTransitionsFromCreepToRatioEstimate() {
        val estimator = ManualGearEstimator()
        estimator.update(4, 2, 900)
        assertEquals("1", estimator.update(4, 2, 900))

        assertEquals("1", estimator.update(4, 30, 1_830))
        assertEquals("2", estimator.update(4, 30, 1_830))
    }

    @Test
    fun consumptionEstimatorReturnsFuelFlowWhileDrivingAndAtIdle() {
        assertEquals(.7, TripConsumptionEstimator.fuelFlowLitresPerHour(0, 900), .001)
        assertEquals(0.0, TripConsumptionEstimator.fuelFlowLitresPerHour(0, 500), .001)
        // 90 km/h at 1,800 rpm: reference 4.0 * (1800 / 1642.4)^0.22 = 4.081 L/100km -> 3.673 L/h
        assertEquals(
            3.673,
            TripConsumptionEstimator.fuelFlowLitresPerHour(90, 1_800),
            .01,
        )
    }

    @Test
    fun consumptionEstimatorFollowsContinuousHighSpeedReferenceWithoutCliff() {
        val at110 = TripConsumptionEstimator.fuelFlowLitresPerHour(110, 2_007)
        val at111 = TripConsumptionEstimator.fuelFlowLitresPerHour(111, 2_026)
        val at120 = TripConsumptionEstimator.fuelFlowLitresPerHour(120, 2_190)
        val at150 = TripConsumptionEstimator.fuelFlowLitresPerHour(150, 2_737)

        assertEquals(5.28, at110, .01)
        assertEquals(6.72, at120, .01)
        assertEquals(13.20, at150, .01)
        assertTrue(at111 / 111.0 > at110 / 110.0)
        assertTrue(at120 / 120.0 > at111 / 111.0)
        assertTrue(at150 / 150.0 > at120 / 120.0)
    }

    @Test
    fun consumptionEstimatorAppliesDfcoAcLoadAndColdStartWarmup() {
        assertEquals(
            0.0,
            TripConsumptionEstimator.fuelFlowLitresPerHour(
                speed = 90,
                rpm = 1_800,
                decelerationFuelCutoff = true,
                acOn = true,
                outsideTempCelsius = 30.0,
                coldStartMultiplier = 1.2,
            ),
            .000_001,
        )
        val idleWithoutAc = TripConsumptionEstimator.fuelFlowLitresPerHour(0, 850, acOn = false)
        val idleCoolAc = TripConsumptionEstimator.fuelFlowLitresPerHour(
            0, 850, acOn = true, outsideTempCelsius = 16.0,
        )
        val idleHotAc = TripConsumptionEstimator.fuelFlowLitresPerHour(
            0, 850, acOn = true, outsideTempCelsius = 32.0,
        )
        assertEquals(0.85, idleCoolAc, .001)
        assertEquals(1.08, idleHotAc, .001)
        assertTrue(idleHotAc > idleCoolAc && idleCoolAc > idleWithoutAc)

        val coldIdle = TripConsumptionEstimator.fuelFlowLitresPerHour(
            0, 850, coldStartMultiplier = 1.20,
        )
        assertEquals(0.84, coldIdle, .001)
    }

    @Test
    fun decelerationFuelCutoffTriggersOnlyOnSustainedInGearDeceleration() {
        val detector = DecelerationFuelCutoffDetector()

        // Steady cruise: never triggers
        assertFalse(detector.observe(90, 1_650, 0L))
        assertFalse(detector.observe(89, 1_630, 500L))
        assertFalse(detector.observe(90, 1_650, 1_000L))

        // Genuine deceleration in gear (>= 2 km/h drop)
        assertFalse(detector.observe(89, 1_630, 1_500L))
        assertTrue(detector.observe(88, 1_610, 2_000L))
        assertTrue(detector.observe(85, 1_550, 2_500L))

        // Accelerating immediately cancels DFCO
        assertFalse(detector.observe(86, 1_580, 3_000L))

        // Coasting in neutral (low RPM) must NOT trigger DFCO
        assertFalse(detector.observe(84, 850, 3_500L))
        assertFalse(detector.observe(80, 850, 4_000L))

        // Re-engage gear and decelerate, then hold flat > 1.5s -> clears
        assertFalse(detector.observe(78, 1_450, 4_500L))
        assertTrue(detector.observe(76, 1_410, 5_000L))
        assertTrue(detector.observe(76, 1_410, 6_000L))
        assertFalse(detector.observe(76, 1_410, 6_600L))
    }

    @Test
    fun coldStartWarmupScalesWithSoakTimeAmbientTempAndEngineRuntime() {
        assertEquals(0.0, ColdStartWarmupModel.coldStartFractionFromSoak(10 * 60_000L), .001)
        assertEquals(0.5, ColdStartWarmupModel.coldStartFractionFromSoak(52_500 * 60L), .01)
        assertEquals(1.0, ColdStartWarmupModel.coldStartFractionFromSoak(120 * 60_000L), .001)
        assertEquals(1.0, ColdStartWarmupModel.coldStartFractionFromSoak(null), .001)

        val coldAtStart = ColdStartWarmupModel.multiplier(5.0, 0L, 1.0)
        val coldMidWarmup = ColdStartWarmupModel.multiplier(5.0, 4 * 60_000L, 1.0)
        val coldWarmedUp = ColdStartWarmupModel.multiplier(5.0, 8 * 60_000L, 1.0)
        val warmAmbientAtStart = ColdStartWarmupModel.multiplier(25.0, 0L, 1.0)

        assertEquals(1.22, coldAtStart, .001)
        assertEquals(1.055, coldMidWarmup, .001)
        assertEquals(1.0, coldWarmedUp, .001)
        assertEquals(1.08, warmAmbientAtStart, .001)
    }

    @Test
    fun tripSessionCutsFuelDuringInGearDecelerationAndAddsAcAndColdStart() {
        val baseline = TripSessionTracker()
        baseline.onTelemetry(90, 1_650, 40, 0L)
        baseline.onTelemetry(88, 1_610, 40, 1_000L)
        val beforeCoast = baseline.onTelemetry(85, 1_550, 40, 2_000L).fuelUsedLitres
        val afterCoast = baseline.onTelemetry(82, 1_500, 40, 3_000L).fuelUsedLitres
        assertEquals(beforeCoast, afterCoast, .000_001)

        val coldWithAc = TripSessionTracker(TripSessionState(coldStartFraction = 1.0))
        val warmNoAc = TripSessionTracker(TripSessionState(coldStartFraction = 0.0))
        coldWithAc.onTelemetry(0, 850, 40, 0L, acOn = true, outsideTempCelsius = 8.0)
        warmNoAc.onTelemetry(0, 850, 40, 0L, acOn = false, outsideTempCelsius = 8.0)
        val coldUsed = coldWithAc.onTelemetry(0, 850, 40, 60_000L, acOn = true, outsideTempCelsius = 8.0).fuelUsedLitres
        val warmUsed = warmNoAc.onTelemetry(0, 850, 40, 60_000L, acOn = false, outsideTempCelsius = 8.0).fuelUsedLitres
        assertTrue(coldUsed > warmUsed)
    }

    @Test
    fun tripSessionPrefersRealObdFuelFlowWithoutCalibrationOrAccelerationDoubleCountingAndFallsBackCleanly() {
        val session = TripSessionTracker(
            TripSessionState(
                virtualFuelLitres = 50.0,
                calibrationFactor = 1.5,
                calibrationAnchorFuelLitres = 50,
            ),
        )
        // Drive 1 hour at 100 km/h with real ECU fuel flow of 5.0 L/h (skipping 1.5x calibration & accel extra)
        session.onTelemetry(
            speedKmh = 100,
            rpm = 1_825,
            fuelLitres = 50,
            elapsedRealtimeMs = 0L,
            obdFuelFlowLitresPerHour = 5.0,
            obdCoolantTempCelsius = 90.0,
        )
        var snapshot = session.onTelemetry(
            speedKmh = 100,
            rpm = 1_825,
            fuelLitres = 50,
            elapsedRealtimeMs = 1_000L,
            obdFuelFlowLitresPerHour = 5.0,
            obdCoolantTempCelsius = 90.0,
        )
        // 5.0 L/h * (1 / 3600) h = 0.00138889 L -> exactly 5.0 L/100km
        assertEquals(5.0, snapshot.averageConsumption, .01)
        assertEquals(0.0, session.state().uncalibratedFuelSinceAnchorLitres, .000_001)

        // When OBD2 drops out (null), seamlessly falls back to calibrated CAN model
        snapshot = session.onTelemetry(
            speedKmh = 100,
            rpm = 1_825,
            fuelLitres = 50,
            elapsedRealtimeMs = 2_000L,
            obdFuelFlowLitresPerHour = null,
        )
        val afterFallback = session.onTelemetry(
            speedKmh = 100,
            rpm = 1_825,
            fuelLitres = 50,
            elapsedRealtimeMs = 3_000L,
            obdFuelFlowLitresPerHour = null,
        )
        assertTrue(afterFallback.fuelUsedLitres > snapshot.fuelUsedLitres)
        assertTrue(session.state().uncalibratedFuelSinceAnchorLitres > 0.0)
    }

    @Test
    fun coolantTemperatureFromObdOverridesBlindWarmupTimer() {
        assertEquals(1.0, ColdStartWarmupModel.multiplierFromCoolantTemp(85.0)!!, .001)
        assertEquals(1.10, ColdStartWarmupModel.multiplierFromCoolantTemp(50.0)!!, .001)
        assertEquals(1.20, ColdStartWarmupModel.multiplierFromCoolantTemp(15.0)!!, .001)
        assertNull(ColdStartWarmupModel.multiplierFromCoolantTemp(null))
    }

    @Test
    fun consumptionEstimatorUsesTheVehicleReferenceOnSecondaryRoads() {
        val consumption = TripConsumptionEstimator
            .fuelFlowLitresPerHour(50, 1_416) / 50.0 * 100.0

        assertTrue(consumption in 4.9..5.0)
    }

    @Test
    fun accelerationFuelCountsOnlyGenuinePositiveSpeedChanges() {
        val estimator = PositiveAccelerationFuelEstimator()

        assertEquals(0.0, estimator.observe(0), .000_001)
        assertEquals(.007356, estimator.observe(80), .000_1)
        assertEquals(0.0, estimator.observe(79), .000_001)
        assertEquals(0.0, estimator.observe(80), .000_001)
        assertEquals(0.0, estimator.observe(75), .000_001)
        assertTrue(estimator.observe(80) > 0.0)
    }

    @Test
    fun tripSessionAppliesCalibratedAccelerationFuelToConsumptionAndRange() {
        val session = TripSessionTracker(
            TripSessionState(
                virtualFuelLitres = 62.0,
                calibrationFactor = 1.5,
            ),
        )
        session.onTelemetry(0, 900, 62, 0L)

        val accelerated = session.onTelemetry(80, 1_800, 62, 100L)
        var driven = accelerated
        repeat(100) { sample ->
            driven = session.onTelemetry(80, 1_800, 62, 200L + sample * 100L)
        }

        assertEquals(.011034, accelerated.fuelUsedLitres, .000_1)
        assertEquals(62.0 - accelerated.fuelUsedLitres, accelerated.virtualFuelLitres, .000_1)
        assertTrue(driven.averageConsumption > 6.9)
        val rangeAtFloor = kotlin.math.round(driven.virtualFuelLitres / 6.9 * 100.0).toInt()
        assertTrue(driven.estimatedRangeKm < rangeAtFloor)
    }

    @Test
    fun tripStatisticsExposeFuelSpentFromInitialAndCurrentCanLevels() {
        val session = TripSessionTracker()

        session.onTelemetry(90, 1_800, 63, 0L)
        val unchanged = session.onTelemetry(90, 1_800, 63, 1_000L).statistics
        val consumed = session.onTelemetry(90, 1_800, 61, 2_000L).statistics

        assertEquals(0.0, unchanged.observedFuelSpentLitres)
        assertEquals(2.0, consumed.observedFuelSpentLitres)
    }

    @Test
    fun fuelSpentKeepsConfirmedCanConsumptionAcrossARefuelWithoutPartialReset() {
        val statistics = journeyStatistics(
            elapsedMs = 60_000L,
            movingElapsedMs = 60_000L,
            distanceKm = 1_663.1,
            maximumSpeedKmh = 176,
            fuelUsedLitres = 135.07,
            confirmedCanFuelUsedLitres = 106.0,
            initialObservedFuelLitres = 63,
            currentObservedFuelLitres = 14,
        )

        assertEquals(106.0, statistics.observedFuelSpentLitres)
    }

    @Test
    fun observedFuelSpentIsUnavailableWithoutBothLevelsAndNeverNegative() {
        assertNull(observedFuelSpent(null, 60))
        assertNull(observedFuelSpent(63, 0))
        assertEquals(0.0, observedFuelSpent(63, 65))
        assertEquals(5.0, observedFuelSpent(null, null, confirmedCanFuelUsedLitres = 5.0))
        assertEquals(6.0, observedFuelSpent(63, 57, confirmedCanFuelUsedLitres = 5.0))
    }

    @Test
    fun tripDistanceAccumulatesOnlyWhileVehicleIsMoving() {
        val session = TripDistanceAccumulator()

        session.advance(speedKmh = 0, elapsedRealtimeMs = 1_000)
        session.advance(speedKmh = 36, elapsedRealtimeMs = 2_000)
        val moving = session.advance(speedKmh = 36, elapsedRealtimeMs = 12_000)
        val stopped = session.advance(speedKmh = 0, elapsedRealtimeMs = 17_000)
        val stillStopped = session.advance(speedKmh = 0, elapsedRealtimeMs = 27_000)

        assertEquals(.1, moving, .000_001)
        assertEquals(.15, stopped, .000_001)
        assertEquals(stopped, stillStopped, .000_001)
    }

    @Test
    fun tripDistanceIgnoresInvalidSpeedAndResetsItsClockAfterTimeMovesBackwards() {
        val session = TripDistanceAccumulator()

        session.advance(speedKmh = -10, elapsedRealtimeMs = 5_000)
        session.advance(speedKmh = 50, elapsedRealtimeMs = 4_000)
        val result = session.advance(speedKmh = 50, elapsedRealtimeMs = 7_600)

        assertEquals(.05, result, .000_001)
    }

    @Test
    fun tripDistanceCanResumeWithinTheSameDeviceBoot() {
        val session = TripDistanceAccumulator(initialDistanceKm = 12.5)

        session.advance(speedKmh = 0, elapsedRealtimeMs = 1_000)

        assertEquals(12.5, session.advance(0, 2_000), .000_001)
    }

    @Test
    fun tripSessionStartsOnFirstPositiveSpeedAndKeepsCountingWhileStopped() {
        val session = TripSessionTracker()

        assertEquals(0L, session.onTelemetry(0, 850, 40, 10_000).elapsedMs)
        assertEquals(0L, session.onTick(15_000).elapsedMs)
        assertEquals(0L, session.onTelemetry(1, 900, 40, 20_000).elapsedMs)
        assertEquals(5_000L, session.onTelemetry(0, 850, 40, 25_000).elapsedMs)
        assertEquals(15_000L, session.onTick(35_000).elapsedMs)
    }

    @Test
    fun tripSessionRestoresMonotonicStartDistanceAndConsumption() {
        val session = TripSessionTracker(
            TripSessionState(
                startedAtElapsedMs = 20_000,
                distanceKm = 12.5,
                fuelUsedLitres = .75,
                virtualFuelLitres = 35.0,
                calibrationFactor = 1.0,
            )
        )

        val restored = session.onTelemetry(0, 850, 35, 50_000)

        assertEquals(30_000L, restored.elapsedMs)
        assertEquals(12.5, restored.distanceKm, .000_001)
        assertEquals(6.0, restored.averageConsumption, .000_001)
        assertEquals(.75, restored.fuelUsedLitres, .000_001)
        assertEquals(20_000L, restored.startedAtElapsedMs)
    }

    @Test
    fun tripSessionAccumulatesRepeatedTelemetryOutsideTheUiLifecycle() {
        val session = TripSessionTracker()

        session.onTelemetry(36, 1_800, 40, 1_000)
        var firstTick = session.onTick(1_000)
        repeat(10) { second ->
            firstTick = session.onTelemetry(36, 1_800, 40, (second + 2L) * 1_000L)
        }
        var secondTick = firstTick
        repeat(10) { second ->
            secondTick = session.onTelemetry(36, 1_800, 40, (second + 12L) * 1_000L)
        }

        assertEquals(.2, secondTick.distanceKm, .000_001)
        assertEquals(20_000L, secondTick.elapsedMs)
        assertEquals(5.5668576, firstTick.averageConsumption, .000_001)
        assertEquals(firstTick.averageConsumption, secondTick.averageConsumption, .000_001)
        assertEquals(.011133715, secondTick.fuelUsedLitres, .000_001)
    }

    @Test
    fun tripSessionIncludesIdleFuelAfterTheTripStarts() {
        val session = TripSessionTracker()

        session.onTelemetry(36, 1_800, 40, 1_000)
        repeat(10) { second -> session.onTelemetry(36, 1_800, 40, (second + 2L) * 1_000L) }
        var result = session.onTelemetry(0, 850, 40, 11_000)
        repeat(10) { second ->
            result = session.onTelemetry(0, 850, 40, (second + 12L) * 1_000L)
        }

        assertEquals(.1, result.distanceKm, .000_001)
        assertEquals(.007511302, result.fuelUsedLitres, .000_001)
        assertEquals(7.511302, result.averageConsumption, .000_001)
    }

    @Test
    fun tripSessionAccountsForIdleFuelBeforeMovementWithoutStartingTheTimer() {
        val session = TripSessionTracker()

        session.onTelemetry(0, 850, 40, 1_000)
        var result = session.onTick(1_000)
        repeat(600) { second ->
            result = session.onTelemetry(0, 850, 40, (second + 2L) * 1_000L)
        }

        assertEquals(0L, result.elapsedMs)
        assertEquals(0.0, result.distanceKm, .000_001)
        assertEquals(0.116666, result.fuelUsedLitres, .000_001)
        assertEquals(0.0, result.averageConsumption, .000_001)
        assertTrue(result.estimatedRangeKm in 577..579)
    }

    @Test
    fun tripSessionDoesNotUseTheInitialConsumptionSpikeForRange() {
        val session = TripSessionTracker()

        session.onTelemetry(0, 850, 40, 1_000)
        repeat(600) { second -> session.onTelemetry(0, 850, 40, (second + 2L) * 1_000L) }
        session.onTelemetry(36, 1_800, 40, 602_000)
        val result = session.onTick(602_100)

        assertEquals(15.0, result.averageConsumption, .000_001)
        assertTrue(result.estimatedRangeKm in 577..579)
    }

    @Test
    fun learnedRangeConsumptionSurvivesARecreatedTripSession() {
        val rangeState = RangeConsumptionState(
            learnedConsumption = 7.2,
            pendingSegmentDistanceKm = .4,
            pendingSegmentFuelLitres = .03,
        )
        val session = TripSessionTracker(TripSessionState(rangeConsumptionState = rangeState))

        val restored = session.onTelemetry(0, 0, 40, 1_000)

        assertTrue(restored.estimatedRangeKm in 555..556)
        assertEquals(rangeState, session.state().rangeConsumptionState)
    }

    @Test
    fun fullTankRangeUsesARealisticVehicleFloor() {
        val session = TripSessionTracker(TripSessionState(virtualFuelLitres = 62.0))

        val result = session.onTelemetry(0, 0, 62, 1_000)

        assertTrue(result.estimatedRangeKm in 898..900)
    }

    @Test
    fun tripSessionStopsExtrapolatingFuelWhenCanTelemetryIsStale() {
        val session = TripSessionTracker()

        session.onTelemetry(0, 850, 40, 1_000)
        val fresh = session.onTick(3_000)
        val stale = session.onTick(601_000)

        assertEquals(.000388888, fresh.fuelUsedLitres, .000_001)
        assertEquals(fresh.fuelUsedLitres, stale.fuelUsedLitres, .000_001)
    }

    @Test
    fun idleFuelDoesNotCreateARangeCliffAtTheFirstKilometre() {
        val session = TripSessionTracker()
        session.onTelemetry(0, 850, 40, 1_000)
        repeat(600) { second -> session.onTelemetry(0, 850, 40, (second + 2L) * 1_000L) }
        session.onTelemetry(36, 1_800, 40, 602_000)
        repeat(99) { second -> session.onTelemetry(36, 1_800, 40, 602_000L + (second + 1L) * 1_000L) }
        val beforeBoundary = session.onTelemetry(36, 1_800, 40, 701_900)
        val afterBoundary = session.onTelemetry(36, 1_800, 40, 702_100)

        assertTrue(beforeBoundary.distanceKm < 1.0)
        assertTrue(afterBoundary.distanceKm > 1.0)
        assertTrue(kotlin.math.abs(afterBoundary.estimatedRangeKm - beforeBoundary.estimatedRangeKm) <= 1)
    }

    @Test
    fun rangeConsumptionGainsRecentInfluenceOnlyWithDrivenDistance() {
        val estimator = RangeConsumptionEstimator()

        assertEquals(6.9, estimator.estimate(15.0, 0.0), .000_001)
        assertEquals(7.386, estimator.estimate(15.0, 1.0), .000_001)
        assertEquals(11.76, estimator.estimate(15.0, 10.0), .000_001)
    }

    @Test
    fun rangeConsumptionNeverUsesRecentConsumptionBelowTheVehicleFloor() {
        val estimator = RangeConsumptionEstimator(
            RangeConsumptionState(learnedConsumption = 3.5),
        )

        assertEquals(4.5, estimator.estimate(3.5, 20.0), .000_001)
        assertEquals(4.5, estimator.state().learnedConsumption, .000_001)
    }

    @Test
    fun rangeConsumptionAdaptsDownwardConservativelyOnSustainedHighwayCruising() {
        val estimator = RangeConsumptionEstimator()

        // Short coast does not cause an optimistic spike
        assertEquals(6.9, estimator.estimate(5.0, 0.0), .000_001)
        // Sustained 10 km efficient driving gently pulls estimate downward (max 25% weight)
        assertEquals(6.425, estimator.estimate(5.0, 10.0), .001)

        // Repeated 1 km segments at 5.2 L/100km teach learnedConsumption below 6.9
        repeat(10) { estimator.add(distanceKm = 1.0, fuelLitres = .052) }
        assertTrue(estimator.state().learnedConsumption < 6.0)
        assertTrue(estimator.state().learnedConsumption >= 4.5)
    }

    @Test
    fun rangeConsumptionLearnsSlowlyFromCompletedKilometres() {
        val estimator = RangeConsumptionEstimator()

        estimator.add(distanceKm = 1.0, fuelLitres = .09)

        assertEquals(7.11, estimator.state().learnedConsumption, .000_001)
        assertEquals(6.9, estimator.estimate(0.0, 0.0), .000_001)
        assertEquals(
            7.11,
            RangeConsumptionEstimator(estimator.state()).estimate(0.0, 0.0),
            .000_001,
        )
    }

    @Test
    fun rangeConsumptionKeepsTheCurrentTripBaselineFixedAcrossLearningBoundaries() {
        val estimator = RangeConsumptionEstimator()

        estimator.add(distanceKm = .999, fuelLitres = .08991)
        val beforeBoundary = estimator.estimate(recentConsumption = 9.0, recentDistanceKm = .999)
        estimator.add(distanceKm = .002, fuelLitres = .00018)
        val afterBoundary = estimator.estimate(recentConsumption = 9.0, recentDistanceKm = 1.001)

        assertEquals(6.9, estimator.baselineConsumption(), .000_001)
        assertEquals(7.11, estimator.state().learnedConsumption, .000_001)
        assertTrue(kotlin.math.abs(afterBoundary - beforeBoundary) < .001)
    }

    @Test
    fun rangeConsumptionProcessesEveryKilometreAndPreservesRemainderFromLargeDelta() {
        val estimator = RangeConsumptionEstimator()

        estimator.add(distanceKm = 2.4, fuelLitres = .216)

        val state = estimator.state()
        assertEquals(7.299, state.learnedConsumption, .000_001)
        assertEquals(.4, state.pendingSegmentDistanceKm, .000_001)
        assertEquals(.036, state.pendingSegmentFuelLitres, .000_001)
        assertEquals(6.9, estimator.baselineConsumption(), .000_001)
    }

    @Test
    fun tripSessionShowsConsumptionFromTheFirstPositiveDistance() {
        val session = TripSessionTracker()

        session.onTelemetry(36, 1_800, 40, 1_000)
        val result = session.onTick(1_100)

        assertEquals(.001, result.distanceKm, .000_001)
        assertEquals(5.5668576, result.averageConsumption, .000_001)
        assertTrue(result.estimatedRangeKm > 0)
    }

    @Test
    fun tripSessionCapsConsumptionWhenAStartedTripStopsAtIdle() {
        val session = TripSessionTracker()

        session.onTelemetry(1, 900, 40, 1_000)
        val result = session.onTelemetry(0, 900, 40, 31_000)

        assertEquals(15.0, result.averageConsumption, .000_001)
        assertEquals(0.0, result.recentConsumption, .000_001)
    }

    @Test
    fun recentConsumptionKeepsOnlyTheLatestTwentyKilometres() {
        val recent = RecentConsumptionTracker()
        repeat(80) { recent.add(.25, .0125) }
        repeat(4) { recent.add(.25, .025) }

        assertEquals(5.25, recent.averageConsumption(), .000_001)
        assertEquals(80, recent.state().completedSegments.size)
    }

    @Test
    fun recentConsumptionStateRoundTripsForSameBootPersistence() {
        val original = RecentConsumptionState(
            completedSegments = listOf(FuelDistanceSegment(.25, .015)),
            currentDistanceKm = .1,
            currentFuelLitres = .008,
        )

        assertEquals(original, decodeRecentConsumptionState(original.encode()))
    }

    @Test
    fun distanceSinceRefuelAccumulatesAcrossDrivingSamples() {
        val tracker = DistanceSinceRefuelTracker(initialDistanceKm = 12.5, initialFuelLitres = 40)

        tracker.advance(speedKmh = 36, fuelLitres = 40, elapsedRealtimeMs = 1_000)
        var result = DistanceSinceRefuelSnapshot(12.5, 40, false)
        repeat(10) { second ->
            result = tracker.advance(
                speedKmh = 36,
                fuelLitres = if (second == 9) 39 else 40,
                elapsedRealtimeMs = (second + 2) * 1_000L,
            )
        }

        assertEquals(12.6, result.distanceKm, .000_001)
        assertFalse(result.statisticsReset)
    }

    @Test
    fun distanceSinceRefuelIgnoresFuelNoise() {
        val tracker = DistanceSinceRefuelTracker(initialDistanceKm = 25.0, initialFuelLitres = 40)

        tracker.advance(0, 42, 1_000)
        val result = tracker.advance(0, 42, 2_000)

        assertEquals(25.0, result.distanceKm, .000_001)
        assertFalse(result.statisticsReset)
    }

    @Test
    fun distanceSinceRefuelRejectsAnIsolatedThreeLitreJump() {
        val tracker = DistanceSinceRefuelTracker(initialDistanceKm = 25.0, initialFuelLitres = 35)

        val spike = tracker.advance(0, 38, 1_000)
        val recovered = tracker.advance(0, 35, 2_000)

        assertFalse(spike.statisticsReset)
        assertFalse(recovered.statisticsReset)
        assertEquals(25.0, recovered.distanceKm, .000_001)
    }

    @Test
    fun refuelDetectorIgnoresIncreasesAtOrBelowFivePercentOfTankCapacity() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 48)

        assertNull(detector.observeDetailed(0, 51))
        assertNull(detector.observeDetailed(0, 51))
        assertEquals(48, detector.baselineFuelLitres())
    }

    @Test
    fun refuelDetectorRequestsConfirmationAboveFiveAndAtOrBelowTenPercent() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 48)

        assertNull(detector.observeDetailed(0, 52))
        val decision = detector.observeDetailed(0, 52)

        assertEquals(
            ConfirmedFuelLevelChange.ConfirmationRequired(
                PendingRefuelConfirmation(
                    baselineFuelLitres = 48,
                    candidateFuelLitres = 52,
                    confirmationSamples = 2,
                ),
            ),
            decision,
        )
        assertEquals(48, detector.baselineFuelLitres())
    }

    @Test
    fun refuelDetectorRequestsConfirmationAtTheUpperIntegerBoundary() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 48)

        assertNull(detector.observeDetailed(0, 54))
        assertEquals(
            ConfirmedFuelLevelChange.ConfirmationRequired(
                PendingRefuelConfirmation(
                    baselineFuelLitres = 48,
                    candidateFuelLitres = 54,
                    confirmationSamples = 2,
                ),
            ),
            detector.observeDetailed(0, 54),
        )
    }

    @Test
    fun refuelDetectorRequestsConfirmationAboveTenPercent() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 48)

        assertNull(detector.observeDetailed(0, 55))
        assertEquals(
            ConfirmedFuelLevelChange.ConfirmationRequired(
                PendingRefuelConfirmation(
                    baselineFuelLitres = 48,
                    candidateFuelLitres = 55,
                    confirmationSamples = 2,
                ),
            ),
            detector.observeDetailed(0, 55),
        )
        assertEquals(48, detector.baselineFuelLitres())
    }

    @Test
    fun confirmedAndRejectedPendingRefuelsAdoptTheObservedLevel() {
        val acceptedDetector = ConfirmedRefuelDetector(initialFuelLitres = 48)
        val accepted = PendingRefuelConfirmation(48, 52, 2)
        acceptedDetector.observeDetailed(0, 52)
        acceptedDetector.observeDetailed(0, 52)
        assertEquals(
            ConfirmedFuelLevelChange.Refuel(52, 48, 2),
            acceptedDetector.confirmPendingRefuel(),
        )
        assertEquals(52, acceptedDetector.baselineFuelLitres())

        val rejectedDetector = ConfirmedRefuelDetector(initialFuelLitres = 48)
        rejectedDetector.observeDetailed(0, 52)
        rejectedDetector.observeDetailed(0, 52)
        assertEquals(accepted, rejectedDetector.readyConfirmation)
        rejectedDetector.rejectPendingRefuel()
        assertEquals(52, rejectedDetector.baselineFuelLitres())
    }

    @Test
    fun answeringARefuelPromptUsesTheLatestFuelAndDoesNotPromptAgain() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 48)
        detector.observeDetailed(0, 52)
        detector.observeDetailed(0, 52)

        detector.observeDetailed(0, 58)
        detector.observeDetailed(0, 58)
        val accepted = detector.confirmPendingRefuel()!!

        assertEquals(58, accepted.fuelLitres)
        assertEquals(58, detector.baselineFuelLitres())
        assertNull(detector.observeDetailed(0, 58))
        assertNull(detector.observeDetailed(0, 58))
    }

    @Test
    fun invalidFuelHidesAPendingPromptAndRecoveredBaselineCancelsIt() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 48)
        detector.observeDetailed(0, 52)
        detector.observeDetailed(0, 52)
        val pending = detector.readyConfirmation

        detector.observeDetailed(0, 0)
        assertEquals(pending, detector.pendingConfirmation)
        assertNull(detector.readyConfirmation)
        assertNull(detector.confirmPendingRefuel())
        detector.observeDetailed(0, 58)
        assertNull(detector.readyConfirmation)
        detector.observeDetailed(0, 58)
        assertEquals(58, detector.readyConfirmation?.candidateFuelLitres)

        detector.observeDetailed(0, 48)
        assertNull(detector.pendingConfirmation)
        assertNull(detector.readyConfirmation)
        assertNull(detector.confirmPendingRefuel())
        assertEquals(48, detector.baselineFuelLitres())
    }

    @Test
    fun manuallyAdoptedFuelLevelReplacesTheDetectorBaseline() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 48)

        detector.adoptFuelLevel(51)

        assertEquals(51, detector.baselineFuelLitres())
        assertNull(detector.observeDetailed(0, 54))
        assertEquals(51, detector.baselineFuelLitres())
    }

    @Test
    fun refuelDetectorDoesNotTurnAnIsolatedLowReadingIntoAFalseRefuel() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 40)

        assertNull(detector.observe(0, 37))
        assertNull(detector.observe(0, 40))
        assertNull(detector.observe(0, 40))
        assertEquals(40, detector.baselineFuelLitres())
    }

    @Test
    fun refuelDetectorDoesNotLearnRepeatedStationaryStartupDip() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 40)

        assertNull(detector.observe(0, 37))
        assertNull(detector.observe(0, 37))
        assertEquals(40, detector.baselineFuelLitres())
        assertNull(detector.observe(0, 40))
        assertNull(detector.observe(0, 40))
        assertEquals(40, detector.baselineFuelLitres())
    }

    @Test
    fun refuelDetectorLearnsConfirmedFuelDropsWhileMoving() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 40)

        assertNull(detector.observe(30, 39))
        assertEquals(ConfirmedFuelLevelChange.Drop(1), detector.observe(30, 39))

        assertEquals(39, detector.baselineFuelLitres())
    }

    @Test
    fun refuelDetectorRejectsStartupDipThatPersistsWhenDrivingBegins() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 40)

        assertNull(detector.observe(0, 37))
        assertNull(detector.observe(30, 37))
        assertNull(detector.observe(30, 37))
        assertEquals(40, detector.baselineFuelLitres())
        assertNull(detector.observe(0, 40))
        assertNull(detector.observe(0, 40))
        assertEquals(40, detector.baselineFuelLitres())
    }

    @Test
    fun distanceSinceRefuelDoesNotResetAfterPersistentStartupDipRecovers() {
        val tracker = DistanceSinceRefuelTracker(initialDistanceKm = 25.0, initialFuelLitres = 40)

        tracker.advance(0, 37, 1_000)
        tracker.advance(30, 37, 2_000)
        tracker.advance(30, 37, 3_000)
        tracker.advance(0, 40, 4_000)
        val recovered = tracker.advance(0, 40, 5_000)

        assertFalse(recovered.statisticsReset)
        assertTrue(recovered.distanceKm > 25.0)
        assertEquals(40, recovered.lastFuelLitres)
    }

    @Test
    fun simpleConsumptionUsesConfirmedCanFuelDrops() {
        val session = TripSessionTracker(
            TripSessionState(lastFuelLitres = 40)
        )

        session.onTelemetry(100, 1_800, 40, 0)
        repeat(359) { index ->
            session.onTelemetry(100, 1_800, 40, (index + 1) * 1_000L)
        }
        session.onTelemetry(100, 1_800, 39, 360_000L)
        val result = session.onTelemetry(100, 1_800, 39, 360_000L)

        assertEquals(1.0, result.confirmedCanFuelUsedLitres, .000_001)
        assertEquals(10.0, result.observedCanConsumption, .000_001)
    }

    @Test
    fun simpleConsumptionSurvivesRecreationAndRefuelling() {
        val session = TripSessionTracker(TripSessionState(lastFuelLitres = 40))
        session.onTelemetry(100, 1_800, 40, 0)
        repeat(359) { index ->
            session.onTelemetry(100, 1_800, 40, (index + 1) * 1_000L)
        }
        session.onTelemetry(100, 1_800, 39, 360_000L)
        session.onTelemetry(100, 1_800, 39, 360_000L)

        val restored = TripSessionTracker(session.state(), refuelDetector = null)
        restored.onTelemetryWithFuelDecision(
            0,
            800,
            46,
            360_000L,
            ConfirmedFuelLevelChange.Refuel(46, 39, 2),
        )
        restored.onTelemetryWithFuelDecision(30, 1_500, 45, 360_000L, null)
        val result = restored.onTelemetryWithFuelDecision(
            30,
            1_500,
            45,
            360_000L,
            ConfirmedFuelLevelChange.Drop(1),
        )

        assertEquals(2.0, result.confirmedCanFuelUsedLitres, .000_001)
        assertEquals(20.0, result.observedCanConsumption, .000_001)
    }

    @Test
    fun distanceSinceRefuelRequiresConfirmationForAGradualAmbiguousFill() {
        val tracker = DistanceSinceRefuelTracker(initialDistanceKm = 25.0, initialFuelLitres = 35)

        tracker.advance(0, 36, 1_000)
        tracker.advance(0, 37, 2_000)
        val candidate = tracker.advance(0, 38, 3_000)
        val confirmed = tracker.advance(0, 39, 4_000)

        assertFalse(candidate.statisticsReset)
        assertFalse(confirmed.statisticsReset)
        assertEquals(25.0, confirmed.distanceKm, .000_001)
        assertEquals(35, confirmed.lastFuelLitres)
    }

    @Test
    fun tripSessionRejectsAnUnconfirmedFuelSpike() {
        val session = TripSessionTracker(
            TripSessionState(
                virtualFuelLitres = 35.0,
                lastFuelLitres = 35,
                calibrationAnchorFuelLitres = 35,
            )
        )

        val spike = session.onTelemetry(0, 0, 38, 1_000)
        val recovered = session.onTelemetry(0, 0, 35, 2_000)

        assertEquals(35.0, spike.virtualFuelLitres, .000_001)
        assertEquals(35.0, recovered.virtualFuelLitres, .000_001)
    }

    @Test
    fun tripSessionDoesNotApplyAnAmbiguousFillBeforeConfirmation() {
        val session = TripSessionTracker(
            TripSessionState(
                virtualFuelLitres = 35.0,
                lastFuelLitres = 35,
                calibrationAnchorFuelLitres = 35,
            )
        )

        session.onTelemetry(0, 0, 36, 1_000)
        session.onTelemetry(0, 0, 37, 2_000)
        val candidate = session.onTelemetry(0, 0, 38, 3_000)
        val confirmed = session.onTelemetry(0, 0, 39, 4_000)

        assertEquals(35.0, candidate.virtualFuelLitres, .000_001)
        assertEquals(35.0, confirmed.virtualFuelLitres, .000_001)
        assertEquals(35, session.state().lastFuelLitres)
    }

    @Test
    fun distanceSinceRefuelWaitsForConfirmationAfterLargeStationaryFuelIncrease() {
        val tracker = DistanceSinceRefuelTracker(initialDistanceKm = 25.0, initialFuelLitres = 35)

        val first = tracker.advance(0, 50, 1_000)
        val pending = tracker.advance(0, 50, 2_000)

        assertEquals(25.0, first.distanceKm, .000_001)
        assertFalse(first.statisticsReset)
        assertEquals(25.0, pending.distanceKm, .000_001)
        assertFalse(pending.statisticsReset)
        assertEquals(35, pending.lastFuelLitres)
    }

    @Test
    fun distanceSinceRefuelDoesNotResetForFuelIncreaseWhileMoving() {
        val tracker = DistanceSinceRefuelTracker(initialDistanceKm = 25.0, initialFuelLitres = 35)

        tracker.advance(50, 35, 0)
        tracker.advance(50, 35, 500)
        tracker.advance(50, 50, 1_000)
        val moving = tracker.advance(50, 50, 2_000)
        tracker.advance(0, 50, 3_000)
        val stoppedAndConfirmed = tracker.advance(0, 50, 4_000)

        assertTrue(moving.distanceKm > 25.0)
        assertFalse(moving.statisticsReset)
        assertFalse(stoppedAndConfirmed.statisticsReset)
        assertTrue(stoppedAndConfirmed.distanceKm > 25.0)
    }

    @Test
    fun oneDurableRefuelDecisionUpdatesTripAndPartialAcrossANewBoot() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 35)
        val trip = TripSessionTracker(
            initialState = TripSessionState(virtualFuelLitres = 35.0, lastFuelLitres = 35),
            refuelDetector = null,
        )
        val partial = DistanceSinceRefuelTracker(
            initialDistanceKm = 25.0,
            initialFuelLitres = 35,
            refuelDetector = null,
        )

        val candidate = detector.observeDetailed(speedKmh = 0, fuelLitres = 42)
        trip.onTelemetryWithFuelDecision(0, 800, 42, 1_000, candidate)
        partial.advanceWithFuelDecision(0, 42, 1_000, candidate)
        detector.observeDetailed(speedKmh = 0, fuelLitres = 42)
        val confirmed = detector.confirmPendingRefuel()!!
        val tripResult = trip.onTelemetryWithFuelDecision(0, 800, 42, 2_000, confirmed)
        val partialResult = partial.advanceWithFuelDecision(0, 42, 2_000, confirmed)

        assertEquals(42.0, tripResult.virtualFuelLitres, .000_001)
        assertEquals(0.0, partialResult.distanceKm, .000_001)
        assertEquals(42, detector.baselineFuelLitres())
    }

    @Test
    fun realRefuelCandidateRejectionHasReasonButOrdinaryNoiseDoesNot() {
        val detector = ConfirmedRefuelDetector(initialFuelLitres = 35)

        repeat(2) { assertNull(detector.observeDetailed(0, 36)) }
        assertNull(detector.observeDetailed(0, 39))
        val rejected = detector.observeDetailed(20, 39)

        assertTrue(rejected is ConfirmedFuelLevelChange.Rejected)
        assertEquals(
            RefuelRejectionReason.VEHICLE_MOVED,
            (rejected as ConfirmedFuelLevelChange.Rejected).reason,
        )
        assertEquals(35, rejected.baselineFuelLitres)
        assertEquals(39, rejected.candidateFuelLitres)
    }

    @Test
    fun gearCoordinatorEmitsConfirmedChangesAndOneSustainedInconsistency() {
        val coordinator = GearTelemetryCoordinator()
        val valid = DrivingSample(speed = 50, rpm = 1_925, rawGearType = 4)

        assertNull(coordinator.updateDetailed(valid).transition)
        val changed = coordinator.updateDetailed(valid)
        assertTrue(changed.transition is GearDecision.Change)
        assertEquals("3", changed.gear)
        assertEquals(38.5, (changed.transition as GearDecision.Change).expectedRatio!!, .000_001)

        val invalid = DrivingSample(speed = 50, rpm = 4_000, rawGearType = 4)
        repeat(3) { assertNull(coordinator.updateDetailed(invalid).transition) }
        val inconsistency = coordinator.updateDetailed(invalid).transition
        assertTrue(inconsistency is GearDecision.Inconsistency)
        assertEquals(38.5, (inconsistency as GearDecision.Inconsistency).expectedRatio!!, .000_001)
        assertNull(coordinator.updateDetailed(invalid).transition)
    }

    @Test
    fun tripStatisticsAccumulateElapsedDistanceAndSpeed() {
        val session = TripSessionTracker()

        session.onTelemetry(60, 1_800, 40, 0L)
        repeat(59) { second ->
            session.onTelemetry(60, 1_800, 40, (second + 1) * 1_000L)
        }
        val statistics = session.onTelemetry(100, 2_400, 40, 60_000L).statistics

        assertEquals(60_000L, statistics.elapsedMs)
        assertEquals(60_000L, statistics.movingElapsedMs)
        assertEquals(1.0, statistics.distanceKm, .000_001)
        assertEquals(100, statistics.maximumSpeedKmh)
        assertEquals(60.0, statistics.averageSpeedKmh, .000_001)
        assertTrue(statistics.calculatedConsumption > 0.0)
        assertEquals(0.0, statistics.observedCanConsumption, .000_001)
    }

    @Test
    fun averageSpeedIncludesStoppedTime() {
        val statistics = journeyStatistics(
            elapsedMs = 120_000L,
            movingElapsedMs = 60_000L,
            distanceKm = 1.0,
            maximumSpeedKmh = 100,
            fuelUsedLitres = .08,
            confirmedCanFuelUsedLitres = 0.0,
        )

        assertEquals(30.0, statistics.averageSpeedKmh, .000_001)
    }

    @Test
    fun tripAverageSpeedIncludesTimeStoppedAfterDriving() {
        val session = TripSessionTracker()

        session.onTelemetry(60, 1_800, 40, 0L)
        repeat(60) { second ->
            session.onTelemetry(60, 1_800, 40, (second + 1) * 1_000L)
        }
        session.onTelemetry(0, 800, 40, 60_000L)
        var statistics = JourneyStatisticsSnapshot()
        repeat(60) { second ->
            statistics = session.onTelemetry(
                speedKmh = 0,
                rpm = 800,
                fuelLitres = 40,
                elapsedRealtimeMs = (second + 61) * 1_000L,
            ).statistics
        }

        assertEquals(120_000L, statistics.elapsedMs)
        assertEquals(60_000L, statistics.movingElapsedMs)
        assertEquals(1.0, statistics.distanceKm, .000_001)
        assertEquals(30.0, statistics.averageSpeedKmh, .000_001)
        assertEquals(60.0, statistics.movingAverageSpeedKmh, .000_001)
    }

    @Test
    fun tripObservedFuelSpentRemainsContinuousAcrossRefuelling() {
        val session = TripSessionTracker(refuelDetector = null)

        session.onTelemetryWithFuelDecision(
            60,
            1_800,
            40,
            0L,
            ConfirmedFuelLevelChange.Initialized,
        )
        val beforeRefuel = session.onTelemetryWithFuelDecision(
            60,
            1_800,
            35,
            1_000L,
            ConfirmedFuelLevelChange.Drop(5),
        ).statistics
        val afterRefuel = session.onTelemetryWithFuelDecision(
            0,
            800,
            45,
            2_000L,
            ConfirmedFuelLevelChange.Refuel(45, 35, 2),
        ).statistics
        val afterAnotherLitre = session.onTelemetryWithFuelDecision(
            60,
            1_800,
            44,
            3_000L,
            null,
        ).statistics

        assertEquals(5.0, beforeRefuel.observedFuelSpentLitres)
        assertEquals(5.0, afterRefuel.observedFuelSpentLitres)
        assertEquals(6.0, afterAnotherLitre.observedFuelSpentLitres)
    }

    @Test
    fun firstTripSampleAfterPersistedRefuelDoesNotCountTheFillAsConsumption() {
        val session = TripSessionTracker(
            initialState = TripSessionState(virtualFuelLitres = 35.0, lastFuelLitres = 35),
            refuelDetector = null,
        )

        val result = session.onTelemetryWithFuelDecision(
            0,
            800,
            45,
            1_000L,
            ConfirmedFuelLevelChange.Refuel(45, 35, 2),
        )

        assertEquals(0.0, result.statistics.observedFuelSpentLitres)
        assertEquals(45.0, result.virtualFuelLitres, .000_001)
    }

    @Test
    fun calibrationFuelLevelRejectsSloshUntilTimeAndDistanceAreStable() {
        val stabilizer = CalibrationFuelLevelStabilizer(
            initialStableFuelLitres = 40,
            requiredStableMs = 2_000L,
            requiredStableDistanceKm = 2.0,
        )

        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 0L, distanceKm = 0.0))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 1_000L, distanceKm = 1.0))
        assertEquals(40, stabilizer.observe(38, elapsedRealtimeMs = 2_000L, distanceKm = 2.0))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 3_000L, distanceKm = 3.0))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 4_000L, distanceKm = 4.0))
        assertEquals(36, stabilizer.observe(36, elapsedRealtimeMs = 5_000L, distanceKm = 5.0))
    }

    @Test
    fun calibrationFuelLevelSurvivesIdleDeduplicationGapsUnderTwentySeconds() {
        val stabilizer = CalibrationFuelLevelStabilizer(
            initialStableFuelLitres = 40,
            requiredStableMs = 120_000L,
            requiredStableDistanceKm = 2.0,
        )

        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 0L, distanceKm = 0.0))
        // 15-second pause at steady idle (observed on Audi A5 MCU) must not wipe candidate
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 15_000L, distanceKm = 0.0))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 30_000L, distanceKm = 0.5))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 45_000L, distanceKm = 1.0))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 60_000L, distanceKm = 1.5))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 75_000L, distanceKm = 1.8))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 90_000L, distanceKm = 1.9))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 105_000L, distanceKm = 2.0))
        assertEquals(36, stabilizer.observe(36, elapsedRealtimeMs = 120_000L, distanceKm = 2.1))
    }

    @Test
    fun calibrationFuelLevelRestartsAfterTelemetryGap() {
        val stabilizer = CalibrationFuelLevelStabilizer(
            initialStableFuelLitres = 40,
            requiredStableMs = 2_000L,
            requiredStableDistanceKm = 2.0,
            maximumObservationGapMs = 1_000L,
        )

        stabilizer.observe(36, elapsedRealtimeMs = 0L, distanceKm = 0.0)
        stabilizer.observe(36, elapsedRealtimeMs = 1_000L, distanceKm = 1.0)
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 3_000L, distanceKm = 3.0))
        assertEquals(40, stabilizer.observe(36, elapsedRealtimeMs = 4_000L, distanceKm = 4.0))
        assertEquals(36, stabilizer.observe(36, elapsedRealtimeMs = 5_000L, distanceKm = 5.0))
    }

    @Test
    fun confirmedCanDropOnlyCorrectsAnUnderestimateAfterFuelStabilizes() {
        val session = TripSessionTracker(
            initialState = TripSessionState(
                virtualFuelLitres = 40.0,
                calibrationFactor = 1.0,
                lastFuelLitres = 40,
                calibrationAnchorFuelLitres = 40,
                uncalibratedFuelSinceAnchorLitres = 2.0,
            ),
            refuelDetector = null,
        )

        session.onTelemetryWithFuelDecision(
            speedKmh = 0,
            rpm = 0,
            fuelLitres = 36,
            elapsedRealtimeMs = 1_000L,
            fuelDecision = ConfirmedFuelLevelChange.Drop(4),
        )

        assertEquals(1.0, session.state().calibrationFactor, .000_001)

        (2..123).forEach { second ->
            session.onTelemetryWithFuelDecision(
                speedKmh = 60,
                rpm = 0,
                fuelLitres = 36,
                elapsedRealtimeMs = second * 1_000L,
                fuelDecision = null,
            )
        }

        assertTrue(session.state().calibrationFactor > 1.0)
        assertTrue(session.state().calibrationFactor <= 1.1)
    }

    @Test
    fun consumptionCalibrationWaitsForFourConfirmedOneLitreDrops() {
        val session = TripSessionTracker(
            initialState = TripSessionState(
                virtualFuelLitres = 40.0,
                calibrationFactor = 1.0,
                lastFuelLitres = 40,
                calibrationAnchorFuelLitres = 40,
                uncalibratedFuelSinceAnchorLitres = 3.2,
            ),
            refuelDetector = null,
        )

        var elapsedRealtimeMs = 0L
        (39 downTo 37).forEach { fuelLitres ->
            elapsedRealtimeMs = stabilizeCalibrationFuel(
                session = session,
                fuelLitres = fuelLitres,
                startedAtMs = elapsedRealtimeMs,
                fuelDecision = ConfirmedFuelLevelChange.Drop(1),
            )
            assertEquals(1.0, session.state().calibrationFactor, .000_001)
            assertEquals(0.0, session.state().calibrationEvidenceLitres, .000_001)
        }

        stabilizeCalibrationFuel(
            session = session,
            fuelLitres = 36,
            startedAtMs = elapsedRealtimeMs,
            fuelDecision = ConfirmedFuelLevelChange.Drop(1),
        )

        assertEquals(1.075, session.state().calibrationFactor, .000_001)
        assertEquals(4.0, session.state().calibrationEvidenceLitres, .000_001)
        assertEquals(36, session.state().calibrationAnchorFuelLitres)
    }

    @Test
    fun consumptionCalibrationWeightsEvidenceAcrossRestoredWindowsAndCapsIt() {
        val firstWindow = TripSessionTracker(
            initialState = TripSessionState(
                virtualFuelLitres = 40.0,
                calibrationFactor = 1.0,
                lastFuelLitres = 40,
                calibrationAnchorFuelLitres = 40,
                uncalibratedFuelSinceAnchorLitres = 3.2,
            ),
            refuelDetector = null,
        )
        stabilizeCalibrationFuel(
            session = firstWindow,
            fuelLitres = 36,
            startedAtMs = 0L,
            fuelDecision = ConfirmedFuelLevelChange.Drop(4),
        )

        assertEquals(1.075, firstWindow.state().calibrationFactor, .000_001)
        assertEquals(4.0, firstWindow.state().calibrationEvidenceLitres, .000_001)

        val restoredWindow = TripSessionTracker(
            initialState = firstWindow.state().copy(
                calibrationAnchorFuelLitres = 36,
                uncalibratedFuelSinceAnchorLitres = 3.2,
            ),
            refuelDetector = null,
        )
        stabilizeCalibrationFuel(
            session = restoredWindow,
            fuelLitres = 32,
            startedAtMs = 0L,
            fuelDecision = ConfirmedFuelLevelChange.Drop(4),
        )

        assertEquals(1.1275, restoredWindow.state().calibrationFactor, .000_001)
        assertEquals(8.0, restoredWindow.state().calibrationEvidenceLitres, .000_001)

        val nearEvidenceCap = TripSessionTracker(
            initialState = TripSessionState(
                virtualFuelLitres = 40.0,
                calibrationFactor = 1.0,
                lastFuelLitres = 40,
                calibrationAnchorFuelLitres = 40,
                uncalibratedFuelSinceAnchorLitres = 3.2,
                calibrationEvidenceLitres = 29.0,
            ),
            refuelDetector = null,
        )
        stabilizeCalibrationFuel(
            session = nearEvidenceCap,
            fuelLitres = 36,
            startedAtMs = 0L,
            fuelDecision = ConfirmedFuelLevelChange.Drop(4),
        )

        assertEquals(30.0, nearEvidenceCap.state().calibrationEvidenceLitres, .000_001)
    }

    @Test
    fun consumptionCalibrationUsesTheExactFivePercentTankBoundaries() {
        fun anchorAfterObserving(fuelLitres: Int): Int? {
            val session = TripSessionTracker(refuelDetector = null)
            stabilizeCalibrationFuel(
                session = session,
                fuelLitres = fuelLitres,
                startedAtMs = 0L,
                fuelDecision = ConfirmedFuelLevelChange.Initialized,
            )
            return session.state().calibrationAnchorFuelLitres
        }

        assertNull(anchorAfterObserving(3))
        assertEquals(4, anchorAfterObserving(4))
        assertEquals(59, anchorAfterObserving(59))
        assertNull(anchorAfterObserving(60))
    }

    @Test
    fun consumptionCalibrationLearnsOnlyInsideTheUsefulTankRange() {
        val nearlyFull = TripSessionTracker(
            initialState = TripSessionState(
                virtualFuelLitres = 63.0,
                calibrationFactor = 1.0,
                lastFuelLitres = 63,
                calibrationAnchorFuelLitres = 63,
                uncalibratedFuelSinceAnchorLitres = 2.0,
            ),
            refuelDetector = null,
        )
        stabilizeCalibrationFuel(
            session = nearlyFull,
            fuelLitres = 59,
            startedAtMs = 0L,
            fuelDecision = ConfirmedFuelLevelChange.Drop(4),
        )

        val usefulRange = TripSessionTracker(
            initialState = TripSessionState(
                virtualFuelLitres = 50.0,
                calibrationFactor = 1.0,
                lastFuelLitres = 50,
                calibrationAnchorFuelLitres = 50,
                uncalibratedFuelSinceAnchorLitres = 2.0,
            ),
            refuelDetector = null,
        )
        stabilizeCalibrationFuel(
            session = usefulRange,
            fuelLitres = 46,
            startedAtMs = 0L,
            fuelDecision = ConfirmedFuelLevelChange.Drop(4),
        )

        val nearlyEmpty = TripSessionTracker(
            initialState = TripSessionState(
                virtualFuelLitres = 7.0,
                calibrationFactor = 1.0,
                lastFuelLitres = 7,
                calibrationAnchorFuelLitres = 7,
                uncalibratedFuelSinceAnchorLitres = 2.0,
            ),
            refuelDetector = null,
        )
        nearlyEmpty.onTelemetryWithFuelDecision(
            speedKmh = 0,
            rpm = 0,
            fuelLitres = 3,
            elapsedRealtimeMs = 1_000L,
            fuelDecision = ConfirmedFuelLevelChange.Drop(4),
        )

        assertEquals(1.0, nearlyFull.state().calibrationFactor, .000_001)
        assertEquals(59, nearlyFull.state().calibrationAnchorFuelLitres)
        assertEquals(0.0, nearlyFull.state().uncalibratedFuelSinceAnchorLitres, .000_001)
        assertTrue(usefulRange.state().calibrationFactor > 1.0)
        assertEquals(1.0, nearlyEmpty.state().calibrationFactor, .000_001)
        assertNull(nearlyEmpty.state().calibrationAnchorFuelLitres)
        assertEquals(0.0, nearlyEmpty.state().uncalibratedFuelSinceAnchorLitres, .000_001)
    }

    @Test
    fun implausibleSpeedsNeverBecomeTripOrPartialMaximums() {
        val trip = TripSessionTracker(
            TripSessionState(maximumSpeedKmh = 655),
            refuelDetector = null,
        )
        val partial = DistanceSinceRefuelTracker(
            initialStatisticsState = DistanceSinceRefuelStatisticsState(maximumSpeedKmh = 655),
            refuelDetector = null,
        )

        val tripMetrics = trip.onTelemetryWithFuelDecision(655, 1_900, 40, 1_000L, null)
        val partialMetrics = partial.advanceWithFuelDecision(655, 40, 1_000L, null)

        assertEquals(0, tripMetrics.maximumSpeedKmh)
        assertEquals(0, partialMetrics.statistics.maximumSpeedKmh)
    }

    @Test
    fun partialReportsOnlyActualMaximumSpeedIncreases() {
        val partial = DistanceSinceRefuelTracker(refuelDetector = null)

        val first = partial.advanceWithFuelDecision(80, 40, 1_000L, null)
        val repeated = partial.advanceWithFuelDecision(80, 40, 2_000L, null)
        val lower = partial.advanceWithFuelDecision(70, 40, 3_000L, null)
        val higher = partial.advanceWithFuelDecision(90, 40, 4_000L, null)

        assertEquals(PartialMaximumSpeedChange(0, 80), first.maximumSpeedChange)
        assertNull(repeated.maximumSpeedChange)
        assertNull(lower.maximumSpeedChange)
        assertEquals(PartialMaximumSpeedChange(80, 90), higher.maximumSpeedChange)
    }

    @Test
    fun averageSpeedIsZeroWithoutElapsedTime() {
        val statistics = journeyStatistics(
            elapsedMs = 0L,
            movingElapsedMs = 0L,
            distanceKm = 1.0,
            maximumSpeedKmh = 100,
            fuelUsedLitres = .08,
            confirmedCanFuelUsedLitres = 0.0,
        )

        assertEquals(0.0, statistics.averageSpeedKmh, .000_001)
        assertEquals(0.0, statistics.movingAverageSpeedKmh, .000_001)
    }

    @Test
    fun partialStatisticsResetOnlyWithAConfirmedRefuel() {
        val tracker = DistanceSinceRefuelTracker(initialFuelLitres = 40)

        tracker.advanceWithFuelDecision(
            speedKmh = 60,
            fuelLitres = 40,
            elapsedRealtimeMs = 0L,
            fuelDecision = ConfirmedFuelLevelChange.Initialized,
            tripFuelUsage = CumulativeFuelUsage(0.0, 0.0),
        )
        var driven = JourneyStatisticsSnapshot()
        repeat(60) { second ->
            val progress = (second + 1) / 60.0
            driven = tracker.advanceWithFuelDecision(
                speedKmh = if (second == 59) 100 else 60,
                fuelLitres = if (second == 59) 39 else 40,
                elapsedRealtimeMs = (second + 1) * 1_000L,
                fuelDecision = if (second == 59) ConfirmedFuelLevelChange.Drop(1) else null,
                tripFuelUsage = CumulativeFuelUsage(.08 * progress, progress),
            ).statistics
        }

        assertEquals(60_000L, driven.elapsedMs)
        assertEquals(60_000L, driven.movingElapsedMs)
        assertEquals(1.0, driven.distanceKm, .000_001)
        assertEquals(100, driven.maximumSpeedKmh)
        assertEquals(60.0, driven.averageSpeedKmh, .000_001)
        assertEquals(8.0, driven.calculatedConsumption, .000_001)
        assertEquals(100.0, driven.observedCanConsumption, .000_001)

        val reset = tracker.advanceWithFuelDecision(
            speedKmh = 0,
            fuelLitres = 45,
            elapsedRealtimeMs = 61_000L,
            fuelDecision = ConfirmedFuelLevelChange.Refuel(45, 39, 2),
            tripFuelUsage = CumulativeFuelUsage(.08, 1.0),
        ).statistics

        assertEquals(JourneyStatisticsSnapshot(observedFuelSpentLitres = 0.0), reset)
        val oneSecondAfterRefuel = tracker.onTick(62_000L).statistics
        assertEquals(1_000L, oneSecondAfterRefuel.elapsedMs)
        assertEquals(0L, oneSecondAfterRefuel.movingElapsedMs)
    }

    @Test
    fun partialStatisticsCanBeResetManuallyWithoutChangingTheTrip() {
        val tracker = DistanceSinceRefuelTracker(initialFuelLitres = 40)
        tracker.advanceWithFuelDecision(
            speedKmh = 60,
            fuelLitres = 40,
            elapsedRealtimeMs = 0L,
            fuelDecision = ConfirmedFuelLevelChange.Initialized,
            tripFuelUsage = CumulativeFuelUsage(0.0, 0.0),
            tripGeneration = 7L,
        )
        tracker.advanceWithFuelDecision(
            speedKmh = 60,
            fuelLitres = 39,
            elapsedRealtimeMs = 60_000L,
            fuelDecision = ConfirmedFuelLevelChange.Drop(1),
            tripFuelUsage = CumulativeFuelUsage(.08, 1.0),
            tripGeneration = 7L,
        )

        val reset = tracker.resetManually(
            fuelLitres = 39,
            elapsedRealtimeMs = 60_000L,
            tripFuelUsage = CumulativeFuelUsage(.08, 1.0),
            tripGeneration = 7L,
        )

        assertEquals(JourneyStatisticsSnapshot(observedFuelSpentLitres = 0.0), reset.statistics)
        assertEquals(39, reset.lastFuelLitres)
        assertFalse(reset.statisticsReset)
    }

    @Test
    fun partialFuelSpentUsesRawLevelsAndRestartsAfterRefuel() {
        val tracker = DistanceSinceRefuelTracker(initialFuelLitres = 63)

        tracker.advanceWithFuelDecision(90, 63, 0L, ConfirmedFuelLevelChange.Initialized)
        val consumed = tracker.advanceWithFuelDecision(90, 61, 1_000L, null).statistics
        val reset = tracker.advanceWithFuelDecision(
            0,
            65,
            2_000L,
            ConfirmedFuelLevelChange.Refuel(65, 61, 2),
        ).statistics

        assertEquals(2.0, consumed.observedFuelSpentLitres)
        assertEquals(0.0, reset.observedFuelSpentLitres)
    }

    @Test
    fun partialStatisticsAndFuelRemainContinuousWhenRefuelDoesNotResetThem() {
        val tracker = DistanceSinceRefuelTracker(initialFuelLitres = 40)

        tracker.advanceWithFuelDecision(
            60,
            40,
            0L,
            ConfirmedFuelLevelChange.Initialized,
            CumulativeFuelUsage(0.0, 0.0),
            tripGeneration = 7L,
        )
        val beforeRefuel = tracker.advanceWithFuelDecision(
            60,
            35,
            60_000L,
            ConfirmedFuelLevelChange.Drop(5),
            CumulativeFuelUsage(.4, 5.0),
            tripGeneration = 7L,
        )
        val afterRefuel = tracker.advanceWithFuelDecision(
            0,
            45,
            61_000L,
            ConfirmedFuelLevelChange.Refuel(45, 35, 2),
            CumulativeFuelUsage(.4, 5.0),
            tripGeneration = 7L,
            resetStatisticsOnRefuel = false,
        )
        val afterAnotherLitre = tracker.advanceWithFuelDecision(
            60,
            44,
            62_000L,
            ConfirmedFuelLevelChange.Drop(1),
            CumulativeFuelUsage(.48, 6.0),
            tripGeneration = 7L,
        )
        val restored = DistanceSinceRefuelTracker(
            initialDistanceKm = afterAnotherLitre.distanceKm,
            initialFuelLitres = afterAnotherLitre.lastFuelLitres,
            initialStatisticsState = tracker.state(),
            refuelDetector = null,
        ).onTick(0L).statistics

        assertTrue(afterRefuel.distanceKm >= beforeRefuel.distanceKm)
        assertTrue(afterRefuel.statistics.elapsedMs >= beforeRefuel.statistics.elapsedMs)
        assertEquals(5.0, afterRefuel.statistics.observedFuelSpentLitres)
        assertEquals(6.0, afterAnotherLitre.statistics.observedFuelSpentLitres)
        assertEquals(6.0, afterAnotherLitre.statistics.confirmedCanFuelUsedLitres, .000_001)
        assertFalse(afterRefuel.statisticsReset)
        assertEquals(6.0, restored.observedFuelSpentLitres)
    }

    @Test
    fun firstPartialSampleAfterPersistedRefuelDoesNotCountTheFillAsConsumption() {
        val tracker = DistanceSinceRefuelTracker(
            initialFuelLitres = 35,
            initialStatisticsState = DistanceSinceRefuelStatisticsState(active = true),
            refuelDetector = null,
        )

        val result = tracker.advanceWithFuelDecision(
            speedKmh = 0,
            fuelLitres = 45,
            elapsedRealtimeMs = 1_000L,
            fuelDecision = ConfirmedFuelLevelChange.Refuel(45, 35, 2),
            resetStatisticsOnRefuel = false,
        )

        assertEquals(0.0, result.statistics.observedFuelSpentLitres)
        assertFalse(result.statisticsReset)
    }

    @Test
    fun partialStatisticsSurviveTrackerRecreation() {
        val tracker = DistanceSinceRefuelTracker(initialFuelLitres = 40)
        tracker.advanceWithFuelDecision(60, 40, 0L, null, CumulativeFuelUsage(0.0, 0.0))
        val before = tracker.advanceWithFuelDecision(
            60,
            39,
            1_000L,
            null,
            CumulativeFuelUsage(.08, 1.0),
        )

        val restored = DistanceSinceRefuelTracker(
            initialDistanceKm = before.distanceKm,
            initialFuelLitres = before.lastFuelLitres,
            initialStatisticsState = tracker.state(),
        )
        val after = restored.advanceWithFuelDecision(
            0,
            39,
            2_000L,
            null,
            CumulativeFuelUsage(.08, 1.0),
        )

        assertEquals(before.statistics, after.statistics)
    }

    @Test
    fun partialStatisticsStopIntegratingWhenTelemetryBecomesStale() {
        val tracker = DistanceSinceRefuelTracker(initialFuelLitres = 40)
        tracker.advanceWithFuelDecision(60, 40, 0L, null)

        tracker.onTick(1_000L)
        val stale = tracker.onTick(5_000L).statistics

        assertEquals(2_000L, stale.elapsedMs)
        assertEquals(2_000L, stale.movingElapsedMs)
        assertEquals(60.0 * 2.0 / 3_600.0, stale.distanceKm, .000_001)
    }

    @Test
    fun partialFuelCheckpointKeepsSameBootHighWaterWithoutDoubleCounting() {
        val tracker = DistanceSinceRefuelTracker(
            initialStatisticsState = DistanceSinceRefuelStatisticsState(
                fuelUsedLitres = 10.0,
                sourceTripFuelUsage = CumulativeFuelUsage(10.0, 2.0),
                sourceTripGeneration = 7L,
                active = true,
            ),
        )

        tracker.onTick(1_000L, CumulativeFuelUsage(9.0, 1.0), tripGeneration = 7L)
        val caughtUp = tracker.onTick(
            2_000L,
            CumulativeFuelUsage(10.1, 2.1),
            tripGeneration = 7L,
        ).statistics

        assertEquals(10.1, caughtUp.fuelUsedLitres, .000_001)
        assertEquals(.1, caughtUp.confirmedCanFuelUsedLitres, .000_001)
    }

    @Test
    fun partialFuelCheckpointRebasesAcrossBoots() {
        val tracker = DistanceSinceRefuelTracker(
            initialStatisticsState = DistanceSinceRefuelStatisticsState(
                fuelUsedLitres = 10.0,
                sourceTripFuelUsage = CumulativeFuelUsage(10.0, 2.0),
                sourceTripGeneration = 7L,
                active = true,
            ),
        )

        tracker.onTick(1_000L, CumulativeFuelUsage(0.0, 0.0), tripGeneration = 8L)
        val nextBoot = tracker.onTick(
            2_000L,
            CumulativeFuelUsage(.1, .1),
            tripGeneration = 8L,
        ).statistics

        assertEquals(10.1, nextBoot.fuelUsedLitres, .000_001)
        assertEquals(.1, nextBoot.confirmedCanFuelUsedLitres, .000_001)
    }

    private fun put16(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value ushr 8).toByte()
        target[offset + 1] = value.toByte()
    }

    private fun stabilizeCalibrationFuel(
        session: TripSessionTracker,
        fuelLitres: Int,
        startedAtMs: Long,
        fuelDecision: ConfirmedFuelLevelChange?,
    ): Long {
        session.onTelemetryWithFuelDecision(
            speedKmh = 60,
            rpm = 0,
            fuelLitres = fuelLitres,
            elapsedRealtimeMs = startedAtMs,
            fuelDecision = fuelDecision,
        )
        (1..121).forEach { second ->
            session.onTelemetryWithFuelDecision(
                speedKmh = 60,
                rpm = 0,
                fuelLitres = fuelLitres,
                elapsedRealtimeMs = startedAtMs + second * 1_000L,
                fuelDecision = null,
            )
        }
        return startedAtMs + 122_000L
    }
}
