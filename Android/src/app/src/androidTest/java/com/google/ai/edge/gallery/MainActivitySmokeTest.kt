package com.google.ai.edge.gallery

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke test: launches the real app (real Hilt graph, real navigation) and confirms it reaches
 * the resumed state without crashing. Catches startup regressions (DI wiring, navigation graph,
 * top-level composables) without needing a full UI interaction test.
 */
@RunWith(AndroidJUnit4::class)
class MainActivitySmokeTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(MainActivity::class.java)

    @Test
    fun tabletControlsRequireSystemBindingAndHaveMetadata() {
        activityRule.scenario.onActivity { activity ->
            val component=android.content.ComponentName(activity,
                com.google.ai.edge.gallery.ui.tablet.TabletAccess::class.java)
            val info=activity.packageManager.getServiceInfo(component,android.content.pm.PackageManager.GET_META_DATA)
            assertEquals(android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE,info.permission)
            assertTrue(info.exported)
            assertEquals(R.xml.tablet_access,info.metaData.getInt("android.accessibilityservice"))
        }
    }

    @Test
    fun installedAppIncludesBothOfflineSetupEntries() {
        activityRule.scenario.onActivity { activity ->
            val catalogue = activity.assets.open("jarvis_catalogue.json").bufferedReader().use {
                com.google.gson.Gson().fromJson(it, com.google.ai.edge.gallery.data.ModelAllowlist::class.java)
            }
            assertTrue(catalogue.models.any { it.name == "Gemma-4-E2B-it" && it.disabled != true })
            assertTrue(catalogue.models.any {
                it.ttsConfig?.engineModelId == "mediapipe_kokoro_82m" && it.disabled != true
            })
        }
    }

    @Test
    fun installedIdentityAndTermsMatchJarvis() {
        activityRule.scenario.onActivity { activity ->
            val app = activity.applicationInfo
            assertEquals("J.A.R.V.I.S. Mark II", app.loadLabel(activity.packageManager).toString())
            assertTrue(activity.getDrawable(app.icon) is AdaptiveIconDrawable)
            val terms = activity.getString(R.string.tos_dialog_body)
            assertTrue(terms.contains("J.A.R.V.I.S. Mark II"))
            assertTrue(terms.contains("https://policies.google.com/terms"))
            assertTrue(terms.contains("https://policies.google.com/privacy"))
            assertTrue(terms.contains("model license terms"))
        }
    }

    @Test
    fun appLaunches_andReachesResumedState() {
        activityRule.scenario.onActivity { activity ->
            assertEquals(Lifecycle.State.RESUMED, activity.lifecycle.currentState)
        }
    }
}
