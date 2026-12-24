package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AppLanguage
import com.example.data.model.AppStrings
import com.example.data.viewmodel.AudioSyncViewModel
import com.example.data.viewmodel.NavigationTab
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

@Composable
fun StreamFrScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler {
        viewModel.setTab(NavigationTab.RECORDER_VAULT)
    }

    val context = LocalContext.current
    val appLanguage by viewModel.appLanguage.collectAsState()
    val isFr = appLanguage == AppLanguage.FR
    val activeChannel by viewModel.activeStreamChannel.collectAsState()
    val channelsList by viewModel.streamChannelsList.collectAsState()

    var customName by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    var rendererCrashed by remember { mutableStateOf(false) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var loadedUrl by remember(retryNonce) { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("stream_fr_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LiveTv,
                        contentDescription = "Live TV FR",
                        tint = CrimsonError,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = AppStrings.streamHeaderTitle(appLanguage),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = AppStrings.streamHeaderSubtitle(appLanguage),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(channelsList, key = { it.id }) { ch ->
                    FilterChip(
                        selected = activeChannel.id == ch.id,
                        onClick = {
                            if (rendererCrashed) {
                                rendererCrashed = false
                                retryNonce++
                            }
                            viewModel.selectStreamChannel(ch)
                        },
                        label = { Text(ch.name) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(androidx.compose.ui.graphics.Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (rendererCrashed) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(SlateSurface)
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = AmberPending,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isFr) {
                                "Le lecteur web a redémarré suite à un arrêt du moteur de rendu."
                            } else {
                                "The web player recovered from a renderer crash."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    rendererCrashed = false
                                    retryNonce++
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("stream_retry_btn")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isFr) "Recharger" else "Reload")
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeChannel.url)))
                                    }
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("stream_open_external_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isFr) "Navigateur" else "Browser")
                            }
                        }
                    }
                } else {
                    key(retryNonce) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                                    }
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    webViewClient = object : WebViewClient() {
                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            rendererCrashed = true
                                            view?.let { deadView ->
                                                runCatching {
                                                    deadView.stopLoading()
                                                    (deadView.parent as? ViewGroup)?.removeView(deadView)
                                                    deadView.destroy()
                                                }
                                            }
                                            return true
                                        }
                                    }
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        mediaPlaybackRequiresUserGesture = true
                                        cacheMode = WebSettings.LOAD_DEFAULT
                                    }
                                    loadedUrl = activeChannel.url
                                    loadUrl(activeChannel.url)
                                }
                            },
                            update = { webView ->
                                if (loadedUrl != activeChannel.url) {
                                    loadedUrl = activeChannel.url
                                    webView.stopLoading()
                                    webView.loadUrl(activeChannel.url)
                                }
                            },
                            onRelease = { webView ->
                                runCatching {
                                    webView.stopLoading()
                                    webView.onPause()
                                    webView.loadUrl("about:blank")
                                    webView.clearHistory()
                                    webView.removeAllViews()
                                    webView.destroy()
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        item {
            val isFr = appLanguage == AppLanguage.FR
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(AppStrings.addCustomStreamTitle(appLanguage), fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text(AppStrings.channelNameLabel(appLanguage)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        label = { Text(AppStrings.channelUrlLabel(appLanguage)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.addCustomChannel(customName, customUrl, if (isFr) "Direct FR" else "Live FR")
                            customName = ""
                            customUrl = ""
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = AppStrings.addAndPlayButton(appLanguage))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(AppStrings.addAndPlayButton(appLanguage))
                    }
                }
            }
        }
    }
}
