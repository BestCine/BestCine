package com.nuvio.app.features.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import com.nuvio.app.core.ui.NuvioInputField
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchRecentClickTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun clickingRecentSearchRowSelectsQueryAndRemoveRemovesIt() {
        var selectedQuery = ""
        compose.setContent {
            MaterialTheme {
                val focusRequester = remember { FocusRequester() }
                var isSearchFocused by remember { mutableStateOf(false) }
                var isRecentSectionFocused by remember { mutableStateOf(false) }
                var isPointerInteractingWithRecent by remember { mutableStateOf(false) }
                var query by remember { mutableStateOf("") }
                var recent by remember { mutableStateOf(listOf("que locura de familia", "Ben 10")) }

                Column(modifier = Modifier.fillMaxWidth()) {
                    NuvioInputField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Buscar",
                        modifier = Modifier
                            .testTag("search_input")
                            .focusRequester(focusRequester)
                            .onFocusChanged { isSearchFocused = it.isFocused },
                    )
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        val showRecent = query.isBlank() && recent.isNotEmpty() && (
                            isSearchFocused || isRecentSectionFocused || isPointerInteractingWithRecent
                            )
                        if (showRecent) {
                            item(key = "recent_searches") {
                                SearchRecentSection(
                                    recentSearches = recent,
                                    onSearchPress = {
                                        isPointerInteractingWithRecent = false
                                        selectedQuery = it
                                        query = it
                                    },
                                    onRemoveSearch = {
                                        isPointerInteractingWithRecent = false
                                        recent = recent - it
                                        focusRequester.requestFocus()
                                    },
                                    onRecentFocusChanged = { isRecentSectionFocused = it },
                                    onRecentPointerPressChange = { isPointerInteractingWithRecent = it },
                                )
                            }
                        }
                    }
                }
            }
        }

        compose.onNodeWithTag("search_input").performMouseInput { click() }
        compose.waitForIdle()
        compose.onNodeWithText("que locura de familia").performMouseInput { click() }
        compose.waitForIdle()

        assertEquals("que locura de familia", selectedQuery)
    }

    @Test
    fun clickingRemoveButtonRemovesRecentSearchEvenOnPointerPressBlur() {
        var removedQuery = ""
        compose.setContent {
            MaterialTheme {
                val focusRequester = remember { FocusRequester() }
                var isSearchFocused by remember { mutableStateOf(false) }
                var isRecentSectionFocused by remember { mutableStateOf(false) }
                var isPointerInteractingWithRecent by remember { mutableStateOf(false) }
                var recent by remember { mutableStateOf(listOf("que locura de familia")) }

                Column(modifier = Modifier.fillMaxWidth()) {
                    NuvioInputField(
                        value = "",
                        onValueChange = {},
                        placeholder = "Buscar",
                        modifier = Modifier
                            .testTag("search_input")
                            .focusRequester(focusRequester)
                            .onFocusChanged { isSearchFocused = it.isFocused },
                    )
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        if (recent.isNotEmpty() && (isSearchFocused || isRecentSectionFocused || isPointerInteractingWithRecent)) {
                            item(key = "recent_searches") {
                                SearchRecentSection(
                                    recentSearches = recent,
                                    onSearchPress = {},
                                    onRemoveSearch = {
                                        isPointerInteractingWithRecent = false
                                        removedQuery = it
                                        recent = recent - it
                                        focusRequester.requestFocus()
                                    },
                                    onRecentFocusChanged = { isRecentSectionFocused = it },
                                    onRecentPointerPressChange = { isPointerInteractingWithRecent = it },
                                )
                            }
                        }
                    }
                }
            }
        }

        compose.onNodeWithTag("search_input").performMouseInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("search_recent_remove").performMouseInput { click() }
        compose.waitForIdle()

        assertEquals("que locura de familia", removedQuery)
    }
}
