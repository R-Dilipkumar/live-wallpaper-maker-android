package io.github.rdilipkumar.livewallpapermaker.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.Flow

private const val LONG_MESSAGE = 60

/** Shows each message at the bottom of the screen; long ones stay longer. */
@Composable
internal fun ShowMessages(messages: Flow<String>, snackbar: SnackbarHostState) {
  LaunchedEffect(messages) {
    messages.collect { snackbar.showSnackbar(it, duration = if (it.length > LONG_MESSAGE) SnackbarDuration.Long else SnackbarDuration.Short) }
  }
}
