package org.jellyfin.mobile.ui.utils

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Shapes
import androidx.compose.material.darkColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = remember {
        @Suppress("MagicNumber")
        darkColors(
            primary = Color(0xFFA47BFF),
            primaryVariant = Color(0xFF6A33C9),
            secondary = Color(0xFFA47BFF),
            secondaryVariant = Color(0xFFA47BFF),
            background = Color(0xFF130C1D),
            surface = Color(0xFF241A38),
            error = Color(0xFFCF6679),
            onPrimary = Color(0xFF1D0D28),
            onSecondary = Color(0xFF1D0D28),
            onBackground = Color.White,
            onSurface = Color.White,
            onError = Color.White,
        )
    }
    MaterialTheme(
        colors = colors,
        shapes = Shapes(
            small = RoundedCornerShape(4.dp),
            medium = RoundedCornerShape(8.dp),
            large = RoundedCornerShape(0.dp),
        ),
        content = content,
    )
}
