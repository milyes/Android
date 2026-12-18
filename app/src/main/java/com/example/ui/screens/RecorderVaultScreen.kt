package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.data.viewmodel.AudioSyncViewModel

@Composable
fun RecorderVaultScreen(
    viewModel: AudioSyncViewModel,
    modifier: Modifier = Modifier
) {
    AudioRecorderScreen(
        viewModel = viewModel,
        modifier = modifier
    )
}
