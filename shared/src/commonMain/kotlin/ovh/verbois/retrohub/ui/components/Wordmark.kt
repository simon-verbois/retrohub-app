package ovh.verbois.retrohub.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import ovh.verbois.retrohub.ui.theme.Palette

/** `retrohub` in the pixel font at its large size, white, with a neon cyan dot. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, color: Color = Color.White) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = color)) { append("retrohub") }
            withStyle(SpanStyle(color = Palette.NeonCyan)) { append(".") }
        },
        modifier.clearAndSetSemantics { contentDescription = "RetroHub" },
        style = MaterialTheme.typography.headlineMedium,
        maxLines = 1,
    )
}
