package com.nuvio.app.features.home

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nuvio.app.core.ui.NuvioShelfSection
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.settings.homescreenSettingsContent
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.layout_addon_name
import org.jetbrains.compose.resources.getString
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeAddonNameTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun switchIsOffByDefaultAndIsSavedAndSynced() {
        val original = HomeCatalogSettingsStorage.loadPayload()
        val repository = HomeCatalogSettingsRepository
        val label = runBlocking { getString(Res.string.layout_addon_name) }
        try {
            HomeCatalogSettingsStorage.savePayload("""{"heroEnabled":true,"showCatalogType":true}""")
            repository.onProfileChanged()
            repository.snapshot()
            assertFalse(repository.uiState.value.showAddonName)
            compose.setContent {
                NuvioTheme {
                    LazyColumn {
                        homescreenSettingsContent(
                            isTablet = true,
                            heroEnabled = false,
                            showCatalogType = true,
                            hideUnreleasedContent = false,
                            items = emptyList(),
                        )
                    }
                }
            }
            compose.onNodeWithText(label).performScrollTo().performClick()
            compose.waitForIdle()
            assertTrue(repository.uiState.value.showAddonName)

            repository.onProfileChanged()
            repository.snapshot()
            assertTrue(repository.uiState.value.showAddonName)

            val synced = repository.exportToSyncPayload()
            assertTrue(synced.showAddonName)
            repository.applyFromRemote(synced.copy(showAddonName = false))
            assertFalse(repository.uiState.value.showAddonName)
        } finally {
            HomeCatalogSettingsStorage.savePayload(original.orEmpty())
            repository.onProfileChanged()
        }
    }

    @Test
    fun rowShowsItsSourceOnlyWhenGiven() {
        var subtitle by mutableStateOf<String?>(null)
        compose.setContent {
            NuvioTheme {
                NuvioShelfSection(title = "Movies For You", entries = emptyList<String>(), subtitle = subtitle) { }
            }
        }
        compose.onNodeWithText("Movies For You").assertIsDisplayed()
        compose.onNodeWithText("from AIOMetadata").assertDoesNotExist()
        compose.runOnIdle { subtitle = "from AIOMetadata" }
        compose.onNodeWithText("from AIOMetadata").assertIsDisplayed()
    }
}
