// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.app.RemoteInput
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.wear.input.RemoteInputIntentHelper

/**
 * The input that belongs to the watch: its keyboard, and speech when the watch offers that. What this returns opens it, with a title.
 *
 * @param onWriting told before and after it covers the app
 * @param onTyped given what was typed, if anything
 */
@Composable
internal fun rememberTextInput(onWriting: (Boolean) -> Unit, onTyped: (String) -> Unit): (title: String) -> Unit {
    val typed by rememberUpdatedState(onTyped)
    val input = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        onWriting(false)
        val text = result.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(TYPED) }?.toString()?.trim()
        if (!text.isNullOrEmpty()) typed(text)
    }
    return { title ->
        onWriting(true)
        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent().also {
            RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(RemoteInput.Builder(TYPED).setLabel(title).build()))
            RemoteInputIntentHelper.putTitleExtra(it, title)
        }
        runCatching { input.launch(intent) }.onFailure { onWriting(false) }
    }
}

private const val TYPED = "typed"
