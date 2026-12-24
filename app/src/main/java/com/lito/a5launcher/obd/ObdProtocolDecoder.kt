package com.lito.a5launcher.obd

/**
 * Pure ELM327 / SAE J1979 / VAG UDS response parser and fuel-rate calculator.
 *
 * Designed around the Audi A5 B8.5 2.0 TDI (ISO 15765-4 CAN 11-bit 500 kbps)
 * paired with a Vgate iCar Pro BLE 4.0 adapter, with deterministic fallback
 * when a specific ECU software revision does not expose a given PID.
 */
internal object ObdProtocolDecoder {

    /** Diesel stoichiometric air-fuel ratio (mass basis). */
    const val DIESEL_STOICHIOMETRIC_AFR = 14.5

    /** EN 590 automotive diesel density in grams per litre at ~15 C. */
    const val DIESEL_DENSITY_GRAMS_PER_LITRE = 835.0

    /**
     * SAE J1979 wideband O2 equivalence ratio (PID 01 24 / 01 34) caps at 1.9999.
     * Above ~1.92 on a diesel (lean idle or overrun) the sensor reading is
     * near saturation and must not be trusted for fuel-flow estimation.
     */
    const val MIN_VALID_DIESEL_LAMBDA = 0.75
    const val MAX_UNSATURATED_DIESEL_LAMBDA = 1.92

    /** Maximum physically plausible fuel flow for a 2.0 TDI (L/h). */
    const val MAX_PLAUSIBLE_FUEL_FLOW_LPH = 60.0

    val INIT_COMMANDS_FAST_CAN: List<String> = listOf(
        "ATZ",
        "ATE0",
        "ATL0",
        "ATS0",
        "ATH0",
        "ATSP6",
        "ATAT1",
    )

    /** Clean raw ELM327 output into normalized lines without prompts or noise. */
    fun cleanLines(rawResponse: String): List<String> = rawResponse
        .replace('\r', '\n')
        .lineSequence()
        .map { it.replace(">", "").trim() }
        .filter { it.isNotEmpty() }
        .filterNot { line ->
            val upper = line.uppercase()
            upper == "SEARCHING..." || upper == "SEARCHING" || upper == "BUS INIT: OK"
        }
        .toList()

    fun isErrorResponse(rawResponse: String): Boolean {
        val upper = rawResponse.uppercase()
        return upper.contains("NO DATA") ||
            upper.contains("UNABLE TO CONNECT") ||
            upper.contains("BUS INIT") && upper.contains("ERROR") ||
            upper.contains("CAN ERROR") ||
            upper.contains("STOPPED") ||
            upper.contains("?") ||
            isUdsNegativeResponse(rawResponse)
    }

    fun isUdsNegativeResponse(rawResponse: String): Boolean {
        val hex = extractHexPayload(rawResponse) ?: return false
        return hex.length >= 6 && hex.startsWith("7F")
    }

    /**
     * Extracts hex bytes from an ELM327 response, stripping optional ISO-TP
     * multi-frame prefixes like `0:` / `1:` and optional spaces.
     */
    fun extractHexPayload(rawResponse: String): String? {
        val lines = cleanLines(rawResponse)
        if (lines.isEmpty()) return null
        val hexBuilder = StringBuilder()
        var isoTpMultiFrame = false
        for (line in lines) {
            val upper = line.uppercase()
            if (
                upper.contains("NO DATA") ||
                upper.contains("ERROR") ||
                upper.contains("UNABLE") ||
                upper.contains("STOPPED") ||
                upper == "?"
            ) {
                continue
            }
            val colonIndex = upper.indexOf(':')
            val content = if (colonIndex in 1..2 && upper.substring(0, colonIndex).all { it.isDigit() || it in 'A'..'F' }) {
                isoTpMultiFrame = true
                upper.substring(colonIndex + 1)
            } else {
                upper
            }
            val cleaned = content.filter { it in '0'..'9' || it in 'A'..'F' }
            if (cleaned.isEmpty()) continue
            // Skip single-byte ISO-TP total length line (e.g. "00A") before "0:..." lines
            if (!isoTpMultiFrame && cleaned.length == 3 && lines.any { it.contains(':') }) {
                continue
            }
            hexBuilder.append(cleaned)
        }
        val hex = hexBuilder.toString()
        return hex.takeIf { it.length >= 4 && it.length % 2 == 0 }
    }

    /**
     * Parses a Mode 01 response for [expectedPid] and returns the payload data
     * bytes (A, B, C, ...), skipping the `41 <PID>` header.
     */
    fun extractMode01DataBytes(rawResponse: String, expectedPid: Int): IntArray? {
        if (isErrorResponse(rawResponse)) return null
        val hex = extractHexPayload(rawResponse) ?: return null
        val header = "41" + expectedPid.and(0xFF).toString(16).uppercase().padStart(2, '0')
        val start = hex.indexOf(header)
        if (start < 0) return null
        val dataHex = hex.substring(start + 4)
        if (dataHex.length < 2 || dataHex.length % 2 != 0) return null
        return hexToIntArray(dataHex)
    }

    /**
     * Parses a UDS Service 0x22 (`62 <DID_HI> <DID_LO> <DATA...>`) response.
     */
    fun extractUds22DataBytes(rawResponse: String, expectedDid: Int): IntArray? {
        if (isErrorResponse(rawResponse)) return null
        val hex = extractHexPayload(rawResponse) ?: return null
        val header = "62" + expectedDid.and(0xFFFF).toString(16).uppercase().padStart(4, '0')
        val start = hex.indexOf(header)
        if (start < 0) return null
        val dataHex = hex.substring(start + 6)
        if (dataHex.length < 2 || dataHex.length % 2 != 0) return null
        return hexToIntArray(dataHex)
    }

    /** Parses a 32-bit supported PIDs bitmap from `01 00`, `01 20`, `01 40`, `01 60`, or `01 80`. */
    fun parseSupportedPidsBitmap(rawResponse: String, queryPid: Int): Long? {
        val bytes = extractMode01DataBytes(rawResponse, queryPid) ?: return null
        if (bytes.size < 4) return null
        return ((bytes[0].toLong() and 0xFF) shl 24) or
            ((bytes[1].toLong() and 0xFF) shl 16) or
            ((bytes[2].toLong() and 0xFF) shl 8) or
            (bytes[3].toLong() and 0xFF)
    }

    /** Mode 01 PID 0x5E: Engine fuel rate in L/h = ((A * 256) + B) * 0.05. */
    fun parseFuelRatePid5E(rawResponse: String): Double? {
        val bytes = extractMode01DataBytes(rawResponse, 0x5E) ?: return null
        if (bytes.size < 2) return null
        val rate = ((bytes[0] shl 8) or bytes[1]) * 0.05
        return rate.takeIf { it.isFinite() && it in 0.0..MAX_PLAUSIBLE_FUEL_FLOW_LPH }
    }

    /**
     * Mode 01 PID 0x9D: Engine fuel rate (multi-fuel) in g/s = ((A * 256) + B) * 0.02,
     * converted to diesel L/h using EN 590 density (835 g/L).
     */
    fun parseFuelRatePid9D(rawResponse: String): Double? {
        val bytes = extractMode01DataBytes(rawResponse, 0x9D) ?: return null
        if (bytes.size < 2) return null
        val gramsPerSec = ((bytes[0] shl 8) or bytes[1]) * 0.02
        val litresPerHour = gramsPerSec * 3_600.0 / DIESEL_DENSITY_GRAMS_PER_LITRE
        return litresPerHour.takeIf { it.isFinite() && it in 0.0..MAX_PLAUSIBLE_FUEL_FLOW_LPH }
    }

    /**
     * UDS 22 F4 5E (standard ISO 14229 mirror of SAE J1979 PID 0x5E):
     * `62 F4 5E <A> <B>` -> ((A * 256) + B) * 0.05 L/h.
     */
    fun parseUdsFuelRateF45E(rawResponse: String): Double? {
        val bytes = extractUds22DataBytes(rawResponse, 0xF45E) ?: return null
        if (bytes.size < 2) return null
        val rate = ((bytes[0] shl 8) or bytes[1]) * 0.05
        return rate.takeIf { it.isFinite() && it in 0.0..MAX_PLAUSIBLE_FUEL_FLOW_LPH }
    }

    /** Mode 01 PID 0x05: Engine coolant temperature = A - 40 C. */
    fun parseCoolantTempCelsius(rawResponse: String): Double? {
        val bytes = extractMode01DataBytes(rawResponse, 0x05) ?: return null
        val temp = bytes[0] - 40.0
        return temp.takeIf { it in -40.0..215.0 }
    }

    /** Mode 01 PID 0x04: Calculated engine load = A * 100 / 255 (%). */
    fun parseEngineLoadPercent(rawResponse: String): Double? {
        val bytes = extractMode01DataBytes(rawResponse, 0x04) ?: return null
        return (bytes[0] * 100.0 / 255.0).coerceIn(0.0, 100.0)
    }

    /** Mode 01 PID 0x0B: Intake manifold absolute pressure = A kPa. */
    fun parseIntakeManifoldPressureKpa(rawResponse: String): Int? {
        val bytes = extractMode01DataBytes(rawResponse, 0x0B) ?: return null
        return bytes[0].coerceIn(0, 255)
    }

    /** Mode 01 PID 0x0C: Engine RPM = ((A * 256) + B) / 4. */
    fun parseRpm(rawResponse: String): Int? {
        val bytes = extractMode01DataBytes(rawResponse, 0x0C) ?: return null
        if (bytes.size < 2) return null
        return ((bytes[0] shl 8) or bytes[1]) / 4
    }

    /** Mode 01 PID 0x10: Mass Air Flow (MAF) = ((A * 256) + B) / 100.0 g/s. */
    fun parseMafGramsPerSec(rawResponse: String): Double? {
        val bytes = extractMode01DataBytes(rawResponse, 0x10) ?: return null
        if (bytes.size < 2) return null
        return ((bytes[0] shl 8) or bytes[1]) / 100.0
    }

    /**
     * Mode 01 PID 0x24 or 0x34: Wideband O2 sensor 1 fuel-air equivalence ratio
     * lambda = (2 / 65536) * ((A * 256) + B), range 0..1.9999.
     */
    fun parseWidebandLambda(rawResponse: String, pid: Int): Double? {
        val bytes = extractMode01DataBytes(rawResponse, pid) ?: return null
        if (bytes.size < 2) return null
        return ((bytes[0] shl 8) or bytes[1]) * 2.0 / 65_536.0
    }

    /**
     * Computes diesel fuel flow (L/h) from MAF (g/s) and wideband lambda when
     * lambda is unsaturated. Returns `null` if lambda is near saturation
     * (lean idle / overrun) so the caller safely falls back to the physics/DFCO model.
     */
    fun dieselFuelFlowFromMafAndLambda(
        mafGramsPerSec: Double?,
        lambdaEquivalenceRatio: Double?,
    ): Double? {
        val maf = mafGramsPerSec?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val lambda = lambdaEquivalenceRatio?.takeIf {
            it.isFinite() && it in MIN_VALID_DIESEL_LAMBDA..MAX_UNSATURATED_DIESEL_LAMBDA
        } ?: return null
        val afr = lambda * DIESEL_STOICHIOMETRIC_AFR
        val fuelGramsPerSec = maf / afr
        val litresPerHour = fuelGramsPerSec * 3_600.0 / DIESEL_DENSITY_GRAMS_PER_LITRE
        return litresPerHour.takeIf { it.isFinite() && it in 0.0..MAX_PLAUSIBLE_FUEL_FLOW_LPH }
    }

    /** Parses `AT RV` battery voltage response (e.g. `14.2V` or `12.6`). */
    fun parseBatteryVoltage(rawResponse: String): Double? {
        val match = BATTERY_VOLTAGE_REGEX.find(rawResponse) ?: return null
        val volts = match.groupValues[1].toDoubleOrNull() ?: return null
        return volts.takeIf { it.isFinite() && it in 6.0..20.0 }
    }

    /** Extracts a concise version string from `ATI` (e.g. `ELM327 v2.3`). */
    fun parseElmVersion(rawResponse: String): String? =
        cleanLines(rawResponse).firstOrNull { !it.equals("OK", ignoreCase = true) }

    /** Extracts protocol description from `AT DPN` / `AT DP`. */
    fun parseProtocolDescription(rawResponse: String): String? =
        cleanLines(rawResponse).firstOrNull { !it.equals("OK", ignoreCase = true) }

    private fun hexToIntArray(hex: String): IntArray =
        IntArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16)
        }

    private val BATTERY_VOLTAGE_REGEX = Regex("(\\d{1,2}\\.\\d{1,2})\\s*V?", RegexOption.IGNORE_CASE)
}
