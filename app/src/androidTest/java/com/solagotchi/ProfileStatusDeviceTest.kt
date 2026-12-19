package com.solagotchi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProfileStatusDeviceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun ageAndMoodAreAnnouncedEvenWhenOnlyTheAgeFitsNextToTheTools() {
        val compact = mutableStateOf(true)
        val ru = mutableStateOf(true)
        ui.setContent {
            val density = Density(LocalDensity.current.density, 1.35f)
            CompositionLocalProvider(LocalDensity provides density) {
                Box(Modifier.width(if (compact.value) 88.dp else 240.dp)) {
                    ProfileStatus(Growth.GUARDIAN.title(ru.value), Mood.STORM.terraceTitle(ru.value), 11)
                }
            }
        }
        fun checkLine(visible: String, spoken: String) {
            ui.onNode(hasStateDescription(spoken)).assertIsDisplayed()
            val results = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(visible, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(results)) }
            assertFalse(results.single().isLineEllipsized(0))
        }
        checkLine("Хранитель", "Хранитель · Тревога")
        ui.runOnIdle { compact.value = false }
        checkLine("Хранитель · Тревога", "Хранитель · Тревога")
        ui.runOnIdle { ru.value = false }
        checkLine("Guardian · Nervous", "Guardian · Nervous")
        ui.runOnIdle { compact.value = true }
        checkLine("Guardian", "Guardian · Nervous")
    }
}
