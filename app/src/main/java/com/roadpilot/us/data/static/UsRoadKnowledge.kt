package com.roadpilot.us.data.static

import com.roadpilot.us.domain.model.CityTimingRule
import com.roadpilot.us.domain.model.HourRange
import com.roadpilot.us.domain.model.OvernightRule
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.util.GeoUtils

data class MountainPassOrHazard(
    val name: String,
    val highway: String,
    val stateCode: String,
    val lat: Double,
    val lon: Double,
    val elevationFt: Int,
    val radiusMiles: Double,
    val hazardType: String,
    val advisory: String,
)

data class FuelGapCorridor(
    val name: String,
    val stateCode: String,
    val lat: Double,
    val lon: Double,
    val radiusMiles: Double,
    val gapMiles: Int,
    val advisory: String,
)

object UsRoadKnowledge {

    val overnightRulesByState: Map<String, OvernightRule> = mapOf(
        "AL" to OvernightRule("AL", OvernightStatus.ALLOWED, null, "AL: Overnight rest area parking generally permitted; watch posted signs."),
        "AZ" to OvernightRule("AZ", OvernightStatus.ALLOWED, null, "AZ: Overnight parking permitted at most ADOT rest areas unless posted."),
        "AR" to OvernightRule("AR", OvernightStatus.ALLOWED, null, "AR: Overnight parking allowed up to 24 hrs at most rest areas."),
        "CA" to OvernightRule("CA", OvernightStatus.TIME_LIMITED, 8, "CA: Caltrans rest areas limit stays to 8 hours max; no camping."),
        "CO" to OvernightRule("CO", OvernightStatus.PROHIBITED, 2, "CO: Overnight camping/sleeping prohibited at CDOT rest areas; use truck stops."),
        "CT" to OvernightRule("CT", OvernightStatus.TIME_LIMITED, 8, "CT: Rest area stays limited; check exit signs or use service plazas."),
        "DE" to OvernightRule("DE", OvernightStatus.ALLOWED, null, "DE: I-95 service plaza allows overnight rest parking."),
        "FL" to OvernightRule("FL", OvernightStatus.TIME_LIMITED, 3, "FL: State rest areas strictly limit stays to 3 hours (Turnpike plazas allow longer)."),
        "GA" to OvernightRule("GA", OvernightStatus.ALLOWED, null, "GA: Overnight sleeping allowed in designated rest areas unless posted."),
        "ID" to OvernightRule("ID", OvernightStatus.TIME_LIMITED, 10, "ID: Rest areas allow up to 10 hours on interstates (8 hrs non-interstate)."),
        "IL" to OvernightRule("IL", OvernightStatus.TIME_LIMITED, 3, "IL: Official rest areas limit parking to 3–4 hours; Oasis/truck stops recommended for sleep."),
        "IN" to OvernightRule("IN", OvernightStatus.ALLOWED, null, "IN: Overnight rest parking permitted at most state rest areas & Toll Road plazas."),
        "IA" to OvernightRule("IA", OvernightStatus.ALLOWED, 24, "IA: Up to 24 hrs allowed at Iowa DOT rest areas; Iowa 80 TA also available on I-80."),
        "KS" to OvernightRule("KS", OvernightStatus.ALLOWED, 24, "KS: Overnight parking permitted at rest areas & Kansas Turnpike plazas."),
        "KY" to OvernightRule("KY", OvernightStatus.TIME_LIMITED, 4, "KY: Rest areas typically limit stops to 4 hours; use Pilot/Love's for full sleep."),
        "LA" to OvernightRule("LA", OvernightStatus.ALLOWED, null, "LA: Overnight parking generally allowed; avoid posted no-overnight welcome centers."),
        "ME" to OvernightRule("ME", OvernightStatus.ALLOWED, null, "ME: Overnight rest allowed at Turnpike service plazas and posted rest areas."),
        "MD" to OvernightRule("MD", OvernightStatus.PROHIBITED, 2, "MD: Overnight sleeping prohibited at most state rest areas; use I-95 travel plazas."),
        "MA" to OvernightRule("MA", OvernightStatus.TIME_LIMITED, 2, "MA: Limited overnight at state rest areas; Mass Pike plazas allow longer rest."),
        "MI" to OvernightRule("MI", OvernightStatus.TIME_LIMITED, 4, "MI: MDOT rest areas generally post 4-hour limits for passenger vehicles."),
        "MN" to OvernightRule("MN", OvernightStatus.TIME_LIMITED, 6, "MN: MnDOT permits brief rest/sleep (typically 4–6 hrs); no camping."),
        "MS" to OvernightRule("MS", OvernightStatus.ALLOWED, null, "MS: Overnight rest generally tolerated at interstate rest areas."),
        "MO" to OvernightRule("MO", OvernightStatus.ALLOWED, 12, "MO: Overnight rest parking allowed unless posted otherwise."),
        "MT" to OvernightRule("MT", OvernightStatus.ALLOWED, null, "MT: Overnight rest permitted at MDT rest areas (check winter closures)."),
        "NE" to OvernightRule("NE", OvernightStatus.ALLOWED, 10, "NE: Rest areas allow 5–10 hour rest stops; plenty of I-80 truck stops."),
        "NV" to OvernightRule("NV", OvernightStatus.TIME_LIMITED, 18, "NV: NDOT rest areas allow up to 18 hours in 2 weeks."),
        "NH" to OvernightRule("NH", OvernightStatus.ALLOWED, null, "NH: Hooksett & interstate rest areas allow overnight rest stops."),
        "NJ" to OvernightRule("NJ", OvernightStatus.TIME_LIMITED, 4, "NJ: NJ Turnpike service plazas allow brief sleep; state rest areas are time-limited."),
        "NM" to OvernightRule("NM", OvernightStatus.ALLOWED, 24, "NM: Up to 24 hrs allowed at NMDOT rest areas unless posted."),
        "NY" to OvernightRule("NY", OvernightStatus.TIME_LIMITED, 3, "NY: NYSDOT rest areas have 3-hour limits (Thruway plazas allow longer rest)."),
        "NC" to OvernightRule("NC", OvernightStatus.PROHIBITED, 4, "NC: Overnight parking prohibited at state rest areas (4-hour max posted)."),
        "ND" to OvernightRule("ND", OvernightStatus.ALLOWED, null, "ND: Overnight rest permitted at NDDOT rest areas."),
        "OH" to OvernightRule("OH", OvernightStatus.ALLOWED, null, "OH: Ohio Turnpike plazas & ODOT rest areas allow overnight rest."),
        "OK" to OvernightRule("OK", OvernightStatus.ALLOWED, null, "OK: Turnpike plazas & rest areas allow overnight rest."),
        "OR" to OvernightRule("OR", OvernightStatus.TIME_LIMITED, 12, "OR: 12-hour limit in any 24-hour period at Oregon rest areas."),
        "PA" to OvernightRule("PA", OvernightStatus.ALLOWED, null, "PA: PA Turnpike service plazas & PennDOT rest areas allow overnight sleep (24h max)."),
        "RI" to OvernightRule("RI", OvernightStatus.PROHIBITED, 2, "RI: Welcome center prohibits overnight parking."),
        "SC" to OvernightRule("SC", OvernightStatus.PROHIBITED, 4, "SC: Overnight parking prohibited at SCDOT rest areas."),
        "SD" to OvernightRule("SD", OvernightStatus.ALLOWED, null, "SD: Overnight rest permitted at I-90/I-29 rest areas."),
        "TN" to OvernightRule("TN", OvernightStatus.TIME_LIMITED, 2, "TN: TDOT rest areas post 2-hour parking limits; use truck stops for sleep."),
        "TX" to OvernightRule("TX", OvernightStatus.ALLOWED, 24, "TX: TxDOT safety rest areas allow up to 24 hours; Buc-ee's & Love's widely available."),
        "UT" to OvernightRule("UT", OvernightStatus.ALLOWED, 24, "UT: UDOT rest areas allow overnight rest up to 24 hrs unless posted."),
        "VT" to OvernightRule("VT", OvernightStatus.ALLOWED, null, "VT: Welcome/rest areas generally allow brief overnight rest."),
        "VA" to OvernightRule("VA", OvernightStatus.PROHIBITED, 2, "VA: VDOT prohibits overnight camping/sleeping at state rest areas; use truck stops."),
        "WA" to OvernightRule("WA", OvernightStatus.TIME_LIMITED, 8, "WA: WSDOT rest areas limit stays to 8 hours."),
        "WV" to OvernightRule("WV", OvernightStatus.ALLOWED, null, "WV: Turnpike plazas & welcome centers allow overnight rest."),
        "WI" to OvernightRule("WI", OvernightStatus.ALLOWED, null, "WI: WisDOT rest areas allow overnight rest (check posted seasonal limits)."),
        "WY" to OvernightRule("WY", OvernightStatus.ALLOWED, null, "WY: WYDOT rest areas allow overnight parking; check wind/I-80 gate closures."),
        "DC" to OvernightRule("DC", OvernightStatus.PROHIBITED, 1, "DC: No interstate rest areas; use MD/VA outer-beltway travel plazas."),
    )

    fun overnightRuleForState(stateCode: String): OvernightRule {
        val code = stateCode.trim().uppercase()
        return overnightRulesByState[code] ?: OvernightRule(
            stateCode = code.ifBlank { "US" },
            status = OvernightStatus.ALLOWED,
            maxHours = null,
            summary = "Verify posted signage; 24-hour truck stops (Love's, Pilot, TA) are safest for multi-hour sleep.",
        )
    }

    val scannerLawStates: Map<String, String> = mapOf(
        "FL" to "Florida restricts mobile police scanners in vehicles unless exempt (amateur radio license / permitted). Fire/DOT weather alerts remain OK.",
        "IN" to "Indiana restricts operating a mobile police scanner in a motor vehicle without an amateur radio license or permit.",
        "KY" to "Kentucky restricts mobile police scanners in vehicles unless licensed/exempt. Consider muting law-enforcement feeds here.",
        "MN" to "Minnesota restricts police-frequency scanners in motor vehicles without an FCC amateur license or permit.",
        "NY" to "New York restricts equipping a motor vehicle with a radio receiver capable of police frequencies (VTL §397).",
    )

    fun scannerLawWarningForState(stateCode: String): String? =
        scannerLawStates[stateCode.trim().uppercase()]

    val highFuelTaxStates: Map<String, String> = mapOf(
        "CA" to "Entering California: fuel prices jump sharply. Top off before crossing the state line.",
        "WA" to "Entering Washington: high fuel taxes ahead — consider refueling before crossing in.",
        "IL" to "Entering Illinois: fuel taxes are elevated near Chicago — refueling in IN/IA/WI often saves $0.40+/gal.",
        "PA" to "Entering Pennsylvania: PA has one of the highest gas/diesel taxes on the East Coast — top off in OH/WV if convenient.",
        "NY" to "Entering New York: higher fuel prices on Thruway plazas — fuel up just prior or off-turnpike.",
    )

    fun defaultCityTimingRules(): List<CityTimingRule> = listOf(
        CityTimingRule(
            id = "chicago",
            cityName = "Chicago",
            stateCode = "IL",
            lat = 41.8781,
            lon = -87.6298,
            radiusMiles = 35.0,
            preferredStartHour = 0,
            preferredEndHour = 4,
            avoidPeakWindows = listOf(HourRange(6, 10), HourRange(14, 19)),
            winterOnly = true,
            note = "Winter rule: Drive through Chicago around 12 AM–4 AM (1 AM sweet spot) for clear lanes & plow clearance.",
            enabled = true,
        ),
        CityTimingRule(
            id = "nyc",
            cityName = "New York / GW Bridge",
            stateCode = "NY",
            lat = 40.8517,
            lon = -73.9527,
            radiusMiles = 30.0,
            preferredStartHour = 23,
            preferredEndHour = 5,
            avoidPeakWindows = listOf(HourRange(6, 10), HourRange(15, 20)),
            winterOnly = false,
            note = "Cross GW Bridge / I-95 metro late night (11 PM–5 AM) to skip bridge/expressway gridlock.",
            enabled = true,
        ),
        CityTimingRule(
            id = "dc",
            cityName = "Washington DC / Beltway",
            stateCode = "DC",
            lat = 38.9072,
            lon = -77.0369,
            radiusMiles = 26.0,
            preferredStartHour = 21,
            preferredEndHour = 5,
            avoidPeakWindows = listOf(HourRange(6, 10), HourRange(15, 19)),
            winterOnly = false,
            note = "I-495/I-95 Capital Beltway is brutal 6–10 AM & 3–7 PM.",
            enabled = true,
        ),
        CityTimingRule(
            id = "atlanta",
            cityName = "Atlanta",
            stateCode = "GA",
            lat = 33.7490,
            lon = -84.3880,
            radiusMiles = 30.0,
            preferredStartHour = 22,
            preferredEndHour = 5,
            avoidPeakWindows = listOf(HourRange(7, 10), HourRange(15, 19)),
            winterOnly = false,
            note = "Pass Atlanta I-75/I-85 connector overnight or midday 10 AM–2 PM.",
            enabled = true,
        ),
        CityTimingRule(
            id = "denver",
            cityName = "Denver",
            stateCode = "CO",
            lat = 39.7392,
            lon = -104.9903,
            radiusMiles = 25.0,
            preferredStartHour = 20,
            preferredEndHour = 6,
            avoidPeakWindows = listOf(HourRange(7, 9), HourRange(15, 18)),
            winterOnly = false,
            note = "Avoid I-25/I-70 mixmaster during rush hour or Friday ski traffic.",
            enabled = true,
        ),
        CityTimingRule(
            id = "dfw",
            cityName = "Dallas / Fort Worth",
            stateCode = "TX",
            lat = 32.7767,
            lon = -96.7970,
            radiusMiles = 32.0,
            preferredStartHour = 21,
            preferredEndHour = 6,
            avoidPeakWindows = listOf(HourRange(7, 9), HourRange(16, 19)),
            winterOnly = false,
            note = "DFW metroplex rush peaks 7–9 AM & 4–7 PM.",
            enabled = true,
        ),
        CityTimingRule(
            id = "houston",
            cityName = "Houston",
            stateCode = "TX",
            lat = 29.7604,
            lon = -95.3698,
            radiusMiles = 30.0,
            preferredStartHour = 21,
            preferredEndHour = 6,
            avoidPeakWindows = listOf(HourRange(6, 9), HourRange(16, 19)),
            winterOnly = false,
            note = "Avoid I-10/I-610 peak commute windows.",
            enabled = true,
        ),
        CityTimingRule(
            id = "la",
            cityName = "Los Angeles",
            stateCode = "CA",
            lat = 34.0522,
            lon = -118.2437,
            radiusMiles = 40.0,
            preferredStartHour = 22,
            preferredEndHour = 5,
            avoidPeakWindows = listOf(HourRange(6, 10), HourRange(14, 20)),
            winterOnly = false,
            note = "Cross LA basin overnight (10 PM–5 AM) to avoid multi-hour congestion.",
            enabled = true,
        ),
        CityTimingRule(
            id = "bay_area",
            cityName = "SF Bay Area",
            stateCode = "CA",
            lat = 37.7749,
            lon = -122.4194,
            radiusMiles = 32.0,
            preferredStartHour = 21,
            preferredEndHour = 5,
            avoidPeakWindows = listOf(HourRange(6, 10), HourRange(15, 19)),
            winterOnly = false,
            note = "Time bridges and I-80/I-580 outside Bay Area rush.",
            enabled = true,
        ),
        CityTimingRule(
            id = "seattle",
            cityName = "Seattle / Tacoma",
            stateCode = "WA",
            lat = 47.6062,
            lon = -122.3321,
            radiusMiles = 26.0,
            preferredStartHour = 21,
            preferredEndHour = 5,
            avoidPeakWindows = listOf(HourRange(6, 9), HourRange(15, 19)),
            winterOnly = false,
            note = "I-5 Seattle corridor slows heavily 6–9 AM & 3–7 PM.",
            enabled = true,
        ),
        CityTimingRule(
            id = "st_louis",
            cityName = "St. Louis",
            stateCode = "MO",
            lat = 38.6270,
            lon = -90.1994,
            radiusMiles = 22.0,
            preferredStartHour = 20,
            preferredEndHour = 6,
            avoidPeakWindows = listOf(HourRange(7, 9), HourRange(16, 18)),
            winterOnly = false,
            note = "I-70/I-44 Mississippi river bridges back up during rush hour.",
            enabled = true,
        ),
        CityTimingRule(
            id = "slc",
            cityName = "Salt Lake City",
            stateCode = "UT",
            lat = 40.7608,
            lon = -111.8910,
            radiusMiles = 22.0,
            preferredStartHour = 20,
            preferredEndHour = 6,
            avoidPeakWindows = listOf(HourRange(7, 9), HourRange(16, 18)),
            winterOnly = false,
            note = "I-15 Wasatch front rush hour 7–9 AM & 4–6 PM.",
            enabled = true,
        ),
        CityTimingRule(
            id = "nashville",
            cityName = "Nashville",
            stateCode = "TN",
            lat = 36.1627,
            lon = -86.7816,
            radiusMiles = 24.0,
            preferredStartHour = 21,
            preferredEndHour = 6,
            avoidPeakWindows = listOf(HourRange(7, 9), HourRange(15, 18)),
            winterOnly = false,
            note = "I-24/I-40/I-65 inner loop backs up heavily in afternoons.",
            enabled = true,
        ),
        CityTimingRule(
            id = "phoenix",
            cityName = "Phoenix",
            stateCode = "AZ",
            lat = 33.4484,
            lon = -112.0740,
            radiusMiles = 28.0,
            preferredStartHour = 20,
            preferredEndHour = 6,
            avoidPeakWindows = listOf(HourRange(7, 9), HourRange(15, 18)),
            winterOnly = false,
            note = "I-10 Broadway Curve & downtown tunnel peak 7–9 AM & 3–6 PM.",
            enabled = true,
        ),
    )

    val mountainPassesAndHazards: List<MountainPassOrHazard> = listOf(
        MountainPassOrHazard(
            name = "Eisenhower-Johnson Tunnel & Vail Pass",
            highway = "I-70",
            stateCode = "CO",
            lat = 39.6780,
            lon = -105.9150,
            elevationFt = 11158,
            radiusMiles = 35.0,
            hazardType = "MOUNTAIN_PASS",
            advisory = "I-70 CO (11,158 ft): Check COtrip chain/traction laws and snow squall risk before climbing.",
        ),
        MountainPassOrHazard(
            name = "Donner Pass",
            highway = "I-80",
            stateCode = "CA",
            lat = 39.3182,
            lon = -120.3296,
            elevationFt = 7239,
            radiusMiles = 28.0,
            hazardType = "MOUNTAIN_PASS",
            advisory = "I-80 Donner Pass (7,239 ft): Caltrans chain controls activate quickly in Sierra snow.",
        ),
        MountainPassOrHazard(
            name = "Snoqualmie Pass",
            highway = "I-90",
            stateCode = "WA",
            lat = 47.4204,
            lon = -121.4139,
            elevationFt = 3022,
            radiusMiles = 24.0,
            hazardType = "MOUNTAIN_PASS",
            advisory = "I-90 Snoqualmie Pass: Watch WSDOT traction/chain advisories and avalanche control closures.",
        ),
        MountainPassOrHazard(
            name = "Cabbage Hill / Deadman Pass",
            highway = "I-84",
            stateCode = "OR",
            lat = 45.5730,
            lon = -118.4310,
            elevationFt = 3600,
            radiusMiles = 22.0,
            hazardType = "MOUNTAIN_PASS",
            advisory = "I-84 OR Cabbage Hill: Steep 6% grades, dense fog, and black ice in cold weather.",
        ),
        MountainPassOrHazard(
            name = "Raton Pass",
            highway = "I-25",
            stateCode = "CO",
            lat = 36.9889,
            lon = -104.4855,
            elevationFt = 7834,
            radiusMiles = 20.0,
            hazardType = "MOUNTAIN_PASS",
            advisory = "I-25 Raton Pass (7,834 ft): Rapid snow accumulation and icy grades at CO/NM border.",
        ),
        MountainPassOrHazard(
            name = "Wyoming I-80 High-Wind Corridor (Elk Mountain / Arlington)",
            highway = "I-80",
            stateCode = "WY",
            lat = 41.6820,
            lon = -106.2150,
            elevationFt = 7700,
            radiusMiles = 65.0,
            hazardType = "HIGH_WIND",
            advisory = "I-80 WY Wind Corridor: Frequent 50+ mph crosswinds, blowing snow, and high-profile blow-over closures.",
        ),
        MountainPassOrHazard(
            name = "Flagstaff / I-40 High Plateau",
            highway = "I-40",
            stateCode = "AZ",
            lat = 35.1983,
            lon = -111.6513,
            elevationFt = 6910,
            radiusMiles = 28.0,
            hazardType = "MOUNTAIN_PASS",
            advisory = "I-40 Flagstaff (6,910 ft): Expect sudden winter snow & black ice despite Arizona location.",
        ),
    )

    val fuelGapCorridors: List<FuelGapCorridor> = listOf(
        FuelGapCorridor(
            name = "I-70 San Rafael Swell (Green River to Salina)",
            stateCode = "UT",
            lat = 38.8930,
            lon = -110.9000,
            radiusMiles = 55.0,
            gapMiles = 106,
            advisory = "106 miles with ZERO gas stations or services between Green River and Salina, UT. Refuel before entering!",
        ),
        FuelGapCorridor(
            name = "I-10 West Texas Desert (Kerrville to Fort Stockton)",
            stateCode = "TX",
            lat = 30.6900,
            lon = -101.2000,
            radiusMiles = 70.0,
            gapMiles = 85,
            advisory = "Long sparse stretch along I-10 West Texas; keep tank above 40%.",
        ),
        FuelGapCorridor(
            name = "I-80 Northern Nevada Corridor (Winnemucca to Wells)",
            stateCode = "NV",
            lat = 40.8200,
            lon = -116.1000,
            radiusMiles = 60.0,
            gapMiles = 70,
            advisory = "Sparse services across Northern Nevada I-80; plan fuel stops at Winnemucca, Battle Mountain, or Elko.",
        ),
    )

    fun stateBoundsEstimate(lat: Double, lon: Double): String {
        // Quick coarse fallback for state code when reverse geocode/NWS hasn't returned yet
        return when {
            lat in 41.2..42.5 && lon in -90.5..-87.0 -> "IL"
            lat in 40.4..43.5 && lon in -96.6..-90.1 -> "IA"
            lat in 40.0..43.0 && lon in -104.0..-95.3 -> "NE"
            lat in 41.0..45.0 && lon in -111.0..-104.0 -> "WY"
            lat in 37.0..41.0 && lon in -109.0..-102.0 -> "CO"
            lat in 37.0..42.0 && lon in -114.0..-109.0 -> "UT"
            lat in 35.0..42.0 && lon in -120.0..-114.0 -> "NV"
            lat in 32.5..42.0 && lon in -124.5..-114.1 -> "CA"
            lat in 38.4..41.9 && lon in -84.8..-80.5 -> "OH"
            lat in 37.8..41.7 && lon in -88.1..-84.8 -> "IN"
            lat in 39.7..42.3 && lon in -80.5..-74.7 -> "PA"
            lat in 40.5..45.0 && lon in -79.8..-71.8 -> "NY"
            lat in 25.8..36.5 && lon in -106.6..-93.5 -> "TX"
            else -> "US"
        }
    }

    fun isWithinHourWindow(hour: Int, startHour: Int, endHour: Int): Boolean {
        return if (startHour <= endHour) {
            hour in startHour..endHour
        } else {
            hour >= startHour || hour <= endHour
        }
    }

    fun isWinterMonth(month1To12: Int): Boolean = month1To12 in listOf(11, 12, 1, 2, 3)

    fun findNearbyHazards(lat: Double, lon: Double): List<MountainPassOrHazard> =
        mountainPassesAndHazards.filter { GeoUtils.milesBetween(lat, lon, it.lat, it.lon) <= it.radiusMiles }

    fun findNearbyFuelGaps(lat: Double, lon: Double): List<FuelGapCorridor> =
        fuelGapCorridors.filter { GeoUtils.milesBetween(lat, lon, it.lat, it.lon) <= it.radiusMiles }

    fun wmoConditionLabel(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly Clear"
        2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing Drizzle"
        61 -> "Light Rain"
        63 -> "Rain"
        65 -> "Heavy Rain"
        66, 67 -> "Freezing Rain"
        71 -> "Light Snow"
        73 -> "Snow"
        75, 77 -> "Heavy Snow"
        80, 81, 82 -> "Rain Showers"
        85, 86 -> "Snow Showers"
        95 -> "Thunderstorm"
        96, 99 -> "Severe T-Storm"
        else -> "Mixed"
    }

    // Approximate state baseline retail averages (Regular, Diesel) in $/gal
    val stateFuelAverages: Map<String, Pair<Double, Double>> = mapOf(
        "AL" to (2.78 to 3.45), "AZ" to (3.35 to 3.72), "AR" to (2.76 to 3.42),
        "CA" to (4.58 to 4.92), "CO" to (2.98 to 3.55), "CT" to (3.18 to 3.85),
        "DE" to (3.02 to 3.65), "FL" to (3.08 to 3.62), "GA" to (2.88 to 3.50),
        "ID" to (3.22 to 3.74), "IL" to (3.28 to 3.78), "IN" to (3.04 to 3.66),
        "IA" to (2.86 to 3.48), "KS" to (2.82 to 3.45), "KY" to (2.88 to 3.50),
        "LA" to (2.74 to 3.40), "ME" to (3.15 to 3.82), "MD" to (3.14 to 3.75),
        "MA" to (3.16 to 3.84), "MI" to (3.08 to 3.68), "MN" to (2.96 to 3.58),
        "MS" to (2.72 to 3.38), "MO" to (2.79 to 3.42), "MT" to (3.12 to 3.65),
        "NE" to (2.88 to 3.50), "NV" to (3.85 to 4.10), "NH" to (3.08 to 3.75),
        "NJ" to (3.08 to 3.74), "NM" to (2.94 to 3.56), "NY" to (3.26 to 3.92),
        "NC" to (2.92 to 3.54), "ND" to (2.94 to 3.56), "OH" to (2.96 to 3.60),
        "OK" to (2.72 to 3.36), "OR" to (3.68 to 4.05), "PA" to (3.28 to 3.94),
        "RI" to (3.12 to 3.78), "SC" to (2.82 to 3.46), "SD" to (2.96 to 3.58),
        "TN" to (2.78 to 3.44), "TX" to (2.74 to 3.38), "UT" to (3.24 to 3.72),
        "VT" to (3.18 to 3.82), "VA" to (2.98 to 3.60), "WA" to (4.08 to 4.48),
        "WV" to (3.02 to 3.66), "WI" to (2.92 to 3.54), "WY" to (3.06 to 3.62),
        "DC" to (3.28 to 3.86),
    )

    fun estimateStationPrices(stateCode: String, brand: String): Triple<Double, Double, String> {
        val code = stateCode.trim().uppercase()
        val (baseReg, baseDiesel) = stateFuelAverages[code] ?: (3.08 to 3.66)
        val b = brand.lowercase()
        val delta = when {
            b.contains("costco") || b.contains("sam") || b.contains("buc-ee") -> -0.14
            b.contains("kwik") || b.contains("quiktrip") || b.contains("qt") || b.contains("maverik") -> -0.06
            b.contains("love") || b.contains("pilot") || b.contains("flying j") || b.contains("ta") || b.contains("petro") -> 0.04
            b.contains("chevron") || b.contains("shell") || b.contains("mobil") -> 0.08
            else -> 0.0
        }
        val reg = ((baseReg + delta) * 100.0).toInt() / 100.0
        val diesel = ((baseDiesel + delta) * 100.0).toInt() / 100.0
        val note = if (code in stateFuelAverages) "Est. $code avg" else "Est. US avg"
        return Triple(reg, diesel, note)
    }

    val stateDotTrafficCams: Map<String, Pair<String, String>> = mapOf(
        "AL" to ("ALGO Traffic Cams" to "https://algotraffic.com/"),
        "AZ" to ("AZ511 Traffic Cams" to "https://az511.gov/"),
        "AR" to ("IDrive Arkansas" to "https://www.idrivearkansas.com/"),
        "CA" to ("Caltrans QuickMap Cams" to "https://quickmap.dot.ca.gov/"),
        "CO" to ("COtrip Live Cams" to "https://www.cotrip.org/"),
        "CT" to ("CTroads Live Cams" to "https://ctroads.org/"),
        "DE" to ("DelDOT Live Cams" to "https://deldot.gov/map/"),
        "DC" to ("DDOT Traffic Cams" to "https://ddot.dc.gov/"),
        "FL" to ("FL511 Traffic Cams" to "https://fl511.com/"),
        "GA" to ("511GA Traffic Cams" to "https://511ga.org/"),
        "ID" to ("Idaho 511 Cams" to "https://511.idaho.gov/"),
        "IL" to ("Getting Around Illinois" to "https://www.gettingaroundillinois.com/"),
        "IN" to ("INDOT TrafficWise" to "https://511in.org/"),
        "IA" to ("Iowa 511 Cams" to "https://www.511ia.org/"),
        "KS" to ("KanDrive Live Cams" to "https://www.kandrive.gov/"),
        "KY" to ("GoKY Traffic Cams" to "https://goky.ky.gov/"),
        "LA" to ("511LA Traffic Cams" to "https://www.511la.org/"),
        "ME" to ("New England 511" to "https://newengland511.org/"),
        "MD" to ("MDOT CHART Cams" to "https://chart.maryland.gov/"),
        "MA" to ("Mass511 Traffic Cams" to "https://mass511.com/"),
        "MI" to ("MiDrive Live Cams" to "https://mdotjboss.state.mi.us/MiDrive/map"),
        "MN" to ("511MN Traffic Cams" to "https://511mn.org/"),
        "MS" to ("MDOT Traffic Cams" to "https://www.mdottraffic.com/"),
        "MO" to ("MoDOT Traveler Map" to "https://traveler.modot.org/map/"),
        "MT" to ("MDT 511 Cams" to "https://www.511mt.net/"),
        "NE" to ("Nebraska 511 Cams" to "https://511.nebraska.gov/"),
        "NV" to ("NV Roads 511 Cams" to "https://www.nvroads.com/"),
        "NH" to ("New England 511" to "https://newengland511.org/"),
        "NJ" to ("511NJ Traffic Cams" to "https://511nj.org/"),
        "NM" to ("NMRoads 511 Cams" to "https://www.nmroads.com/"),
        "NY" to ("511NY Traffic Cams" to "https://511ny.org/"),
        "NC" to ("DriveNC 511 Cams" to "https://drivenc.gov/"),
        "ND" to ("ND Roads 511 Cams" to "https://travel.dot.nd.gov/"),
        "OH" to ("OHGO Traffic Cams" to "https://www.ohgo.com/"),
        "OK" to ("OKTraffic Live Cams" to "https://oktraffic.org/"),
        "OR" to ("TripCheck Oregon Cams" to "https://www.tripcheck.com/"),
        "PA" to ("511PA Live Cams" to "https://www.511pa.com/"),
        "RI" to ("RIDOT Travel Map" to "https://www.dot.ri.gov/travel/"),
        "SC" to ("511SC Traffic Cams" to "https://www.511sc.org/"),
        "SD" to ("SD511 Traffic Cams" to "https://sd511.org/"),
        "TN" to ("TDOT SmartWay Cams" to "https://smartway.tn.gov/traffic"),
        "TX" to ("DriveTexas 511 Cams" to "https://drivetexas.org/"),
        "UT" to ("UDOT Traffic Cams" to "https://www.udottraffic.utah.gov/"),
        "VT" to ("New England 511" to "https://newengland511.org/"),
        "VA" to ("511 Virginia Cams" to "https://www.511virginia.org/"),
        "WA" to ("WSDOT Traffic Cams" to "https://wsdot.com/Travel/Real-time/Map/"),
        "WV" to ("WV511 Traffic Cams" to "https://www.wv511.org/"),
        "WI" to ("511WI Traffic Cams" to "https://511wi.gov/"),
        "WY" to ("WYDOT 511 Cams" to "https://www.wyoroad.info/"),
    )

    fun dotTrafficCamPortal(stateCode: String): Pair<String, String> =
        stateDotTrafficCams[stateCode.trim().uppercase()]
            ?: ("FHWA National 511 Directory" to "https://ops.fhwa.dot.gov/511/511map/index.htm")
}
