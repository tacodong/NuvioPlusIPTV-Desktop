package com.nuvio.app.core.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.window.Dialog
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DesktopThemeContentColorTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun suppliesPrimaryTextColorWithoutASurfaceInAppAndDialog() {
        var expected = Color.Unspecified
        var appColor = Color.Unspecified
        var dialogColor = Color.Unspecified
        compose.setContent {
            NuvioTheme {
                val primaryText = MaterialTheme.nuvio.colors.textPrimary
                val inherited = LocalContentColor.current
                SideEffect {
                    expected = primaryText
                    appColor = inherited
                }
                Dialog(onDismissRequest = {}) {
                    val inheritedInDialog = LocalContentColor.current
                    SideEffect { dialogColor = inheritedInDialog }
                    Text("Dialog content")
                }
            }
        }
        compose.runOnIdle {
            assertNotEquals(Color.Unspecified, expected)
            assertEquals(expected, appColor)
            assertEquals(expected, dialogColor)
        }
    }
}
