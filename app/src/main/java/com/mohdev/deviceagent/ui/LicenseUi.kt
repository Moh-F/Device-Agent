// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohdev.deviceagent.core.LicText
import com.mohdev.deviceagent.core.License
import com.mohdev.deviceagent.core.Settings
import kotlinx.coroutines.launch

/** Licence dialogs over every screen (AppState.lic): 1 = state and actions, 2 = activation code, 3 = licence key. */
@Composable
fun LicenseDialogs() {
    val lang = Settings.lang()
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var moveAsk by remember { mutableStateOf(false) }   // the licence key was moved too often this year
    when (AppState.lic) {
        1 -> {
            LaunchedEffect(Unit) { License.allowed() }   // fresh state when the dialog opens
            val allowed = !License.enabled || License.state.allowed
            val st = License.state.st
            val key = License.payload?.key?.takeIf { st != "off" }
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { first.requestFocus() } }
            fun run(block: suspend () -> String) { msg = "…"; scope.launch { msg = runCatching { block() }.getOrElse { LicText.error(lang, it) } } }
            AlertDialog(
                onDismissRequest = { AppState.lic = 0; msg = "" },
                title = { Text(if (allowed) LicText.title.get(lang) else LicText.needed.get(lang)) },
                text = {
                    Column {
                        Text(LicText.state(lang), fontSize = 17.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("${LicText.device.get(lang)}: ${License.pubId}", fontSize = 16.sp)
                        if (key != null) {
                            Text("${LicText.key.get(lang)}: ${com.mohdev.deviceagent.core.LicRules.fmtKey(key)}", fontSize = 16.sp)
                            Text(LicText.keyHint.get(lang), fontSize = 13.sp)
                        }
                        if (!allowed) { Spacer(Modifier.height(8.dp)); Text(LicText.neededMsg.get(lang), fontSize = 14.sp) }
                        if (msg.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Text(msg, fontSize = 14.sp) }
                        Spacer(Modifier.height(12.dp))
                        // a column of full-width buttons: easy to walk with the remote, easy to tap
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { msg = ""; AppState.lic = 2 }, Modifier.fillMaxWidth().focusRing().focusRequester(first)) { Text(LicText.redeem.get(lang)) }
                            if (st == "trial" || st == "expired") OutlinedButton(onClick = { run { License.request("trial"); LicText.requestSent.get(lang) } }, Modifier.fillMaxWidth().focusRing()) { Text(LicText.request.get(lang)) }
                            OutlinedButton(onClick = { run { License.check(); LicText.state(lang) } }, Modifier.fillMaxWidth().focusRing()) { Text(LicText.checkNow.get(lang)) }
                            OutlinedButton(onClick = { msg = ""; AppState.lic = 3 }, Modifier.fillMaxWidth().focusRing()) { Text(LicText.transfer.get(lang)) }
                            if (moveAsk) OutlinedButton(onClick = { run { License.request("transfer"); LicText.requestSent.get(lang) } }, Modifier.fillMaxWidth().focusRing()) { Text(LicText.requestMove.get(lang)) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { AppState.lic = 0; msg = "" }, modifier = Modifier.focusRing()) { Text(Names.close.get(lang)) } },
            )
        }
        2, 3 -> {
            val code = AppState.lic == 2
            var v by remember { mutableStateOf("") }
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { first.requestFocus() } }
            fun submit() {
                if (v.isBlank()) return
                val text = v
                AppState.lic = 1; msg = "…"
                scope.launch {
                    msg = runCatching { if (code) License.redeem(text) else License.transfer(text) }
                        .fold({ LicText.ok.get(lang) + " · " + LicText.state(lang) }, { e ->
                            if ((e as? com.mohdev.deviceagent.core.LicError)?.error == "limit") moveAsk = true
                            LicText.error(lang, e)
                        })
                }
            }
            AlertDialog(
                onDismissRequest = { AppState.lic = 1 },
                title = { Text((if (code) LicText.redeem else LicText.transfer).get(lang)) },
                text = {
                    Column {
                        Text((if (code) LicText.redeemHint else LicText.transferHint).get(lang), fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = v, onValueChange = { v = it.uppercase().take(24) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth().focusRequester(first),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                        )
                    }
                },
                confirmButton = { Button(onClick = { submit() }, modifier = Modifier.focusRing()) { Text(LicText.send.get(lang)) } },
                dismissButton = { TextButton(onClick = { AppState.lic = 1 }, modifier = Modifier.focusRing()) { Text(LicText.cancel.get(lang)) } },
            )
        }
    }
}
