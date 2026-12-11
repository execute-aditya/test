package com.waysync.app.feature.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.waysync.app.BuildConfig
import com.waysync.app.R
import com.waysync.app.core.designsystem.WaySyncLayout
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit = {}) {
    LaunchedEffect(Unit) {
        delay(1000)
        onFinished()
    }
    val colors = MaterialTheme.colorScheme
    val captionColor = colors.onPrimary.copy(alpha = 0.95f)
    Surface(color = colors.primary, contentColor = colors.onPrimary) {
        Column(
            // Reserve Stitch's header and footer spacing while respecting larger system bars.
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets(top = 38.dp, bottom = 36.dp)))
                .padding(horizontal = WaySyncLayout.PageMargin),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    modifier = Modifier.size(96.dp),
                    shape = MaterialTheme.shapes.large,
                    color = colors.surface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.ic_waysync), contentDescription = null)
                    }
                }
                Text(
                    text = stringResource(R.string.app_name),
                    modifier = Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.displaySmall,
                )
                Text(
                    text = stringResource(R.string.splash_tagline),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = captionColor,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = stringResource(R.string.splash_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = captionColor,
            )
        }
    }
}
