package app.seatcue.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** A stand-in screen for features not built yet. */
@Composable
fun Placeholder(name: String) {
    Box(Modifier.fillMaxSize(), Alignment.Center) { Text(name) }
}
