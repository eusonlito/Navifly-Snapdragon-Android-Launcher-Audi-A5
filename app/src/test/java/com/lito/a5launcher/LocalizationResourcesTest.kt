package com.lito.a5launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationResourcesTest {
    @Test
    fun spanishContainsEveryTranslatableBaseString() {
        val base = stringNames(File("src/main/res/values/strings.xml"))
        val spanish = stringNames(File("src/main/res/values-es/strings.xml"))
        assertEquals(base, spanish + setOf("app_name"))
    }

    @Test
    fun bothLanguagesExposeSystemAndDashboardLabels() {
        val required = setOf(
            "launcher_settings_tab_logs",
            "launcher_settings_tab_themes",
            "launcher_settings_tab_system",
            "language_spanish",
            "language_english",
            "dashboard_time",
            "dashboard_trip",
            "dashboard_consumption",
            "dashboard_refuel_distance",
            "dashboard_range",
            "dashboard_odometer",
            "dashboard_fuel",
            "dashboard_witnesses",
            "home_theme_classic",
            "home_theme_horizon",
            "home_theme_facets",
            "home_theme_telemetry",
            "home_theme_map",
            "home_theme_sport_rs",
            "home_theme_galaxy",
            "home_theme_adventure",
            "home_theme_submarine",
            "home_theme_moon",
            "functional_logs_capture",
            "functional_logs_export_all",
            "functional_logs_delete",
            "functional_logs_delete_all_button",
            "functional_logs_delete_category",
            "functional_logs_empty",
            "functional_logs_retry",
            "functional_logs_category_refuel_partial",
            "functional_logs_category_trip_session",
            "functional_logs_category_consumption_range",
            "functional_logs_category_gear_estimation",
            "functional_logs_summary_refuel_confirmed",
            "functional_logs_summary_gear_inconsistency",
            "journey_history_export",
            "journey_history_exported",
            "journey_history_export_failed",
            "journey_history_export_file",
        )
        assertTrue(stringNames(File("src/main/res/values/strings.xml")).containsAll(required))
        assertTrue(stringNames(File("src/main/res/values-es/strings.xml")).containsAll(required))
    }

    private fun stringNames(file: File): Set<String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        return buildSet {
            for (index in 0 until nodes.length) {
                add(nodes.item(index).attributes.getNamedItem("name").nodeValue)
            }
        }
    }
}
