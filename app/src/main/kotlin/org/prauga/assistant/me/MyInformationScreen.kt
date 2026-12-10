// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.me

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotCard
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.context.MyCard
import org.prauga.assistant.context.Relation

@Composable
fun MyInformationScreen(onBack: () -> Unit, viewModel: MyInformationViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var notice by rememberSaveable { mutableStateOf<MyInformationNotice?>(null) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(viewModel) { viewModel.notice.collect { notice = it } }
    Column(Modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.me_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            item { Note(stringResource(R.string.me_body)) }
            item { CardEditor(state.card, viewModel::onEvent) }
            item { Title(stringResource(R.string.me_relations_title)) }
            item { Note(stringResource(R.string.me_relations_hint)) }
            items(state.relations, key = { it.name }) { relation ->
                RelationRow(relation) {
                    viewModel.onEvent(MyInformationEvent.RemoveRelation(relation.name))
                }
            }
            item { RelationEditor(viewModel::onEvent) }
            if (!state.isEmpty) {
                item {
                    TextButton(onClick = { clearing = true }) {
                        Text(stringResource(R.string.me_clear))
                    }
                }
            }
        }
    }
    PvotDialog(
        visible = notice != null,
        onDismissRequest = { notice = null },
        title =
            when (notice) {
                MyInformationNotice.NO_CARD -> stringResource(R.string.me_no_card)
                MyInformationNotice.RELATION_INCOMPLETE ->
                    stringResource(R.string.me_relation_incomplete)
                null -> null
            },
    ) {
        PvotDialogAction(stringResource(R.string.dismiss), { notice = null })
    }
    PvotDialog(
        visible = clearing,
        onDismissRequest = { clearing = false },
        title = stringResource(R.string.me_clear_title),
        message = stringResource(R.string.me_clear_body),
        destructive = true,
    ) {
        PvotDialogAction(
            stringResource(R.string.me_clear),
            {
                viewModel.onEvent(MyInformationEvent.Clear)
                clearing = false
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), { clearing = false })
    }
}

@Composable
private fun CardEditor(card: MyCard, onEvent: (MyInformationEvent) -> Unit) {
    val context = LocalContext.current
    var name by rememberSaveable(card) { mutableStateOf(card.name) }
    var phone by rememberSaveable(card) { mutableStateOf(card.phone) }
    var email by rememberSaveable(card) { mutableStateOf(card.email) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
            if (uri != null) onEvent(MyInformationEvent.UseContact(uri))
        }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                when (pending) {
                    PROFILE -> onEvent(MyInformationEvent.UseProfile)
                    CONTACT -> picker.launch(null)
                }
            }
            pending = null
        }
    val withContacts: (String) -> Unit = { action ->
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        when {
            !granted -> {
                pending = action
                permission.launch(Manifest.permission.READ_CONTACTS)
            }
            action == PROFILE -> onEvent(MyInformationEvent.UseProfile)
            else -> picker.launch(null)
        }
    }
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            Title(stringResource(R.string.me_card_title))
            Field(name, { name = it }, stringResource(R.string.me_field_name), KeyboardType.Text)
            Field(
                phone,
                { phone = it },
                stringResource(R.string.me_field_phone),
                KeyboardType.Phone,
            )
            Field(
                email,
                { email = it },
                stringResource(R.string.me_field_email),
                KeyboardType.Email,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
                OutlinedButton(onClick = { withContacts(PROFILE) }) {
                    Text(stringResource(R.string.me_use_profile))
                }
                OutlinedButton(onClick = { withContacts(CONTACT) }) {
                    Text(stringResource(R.string.me_use_contact))
                }
            }
            val changed = MyCard(name, phone, email) != card
            TextButton(
                enabled = changed,
                onClick = { onEvent(MyInformationEvent.SaveCard(MyCard(name, phone, email))) },
            ) {
                Text(stringResource(R.string.me_save))
            }
        }
    }
}

@Composable
private fun RelationRow(relation: Relation, onRemove: () -> Unit) {
    PvotCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = PvotSpacing.L),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = PvotSpacing.M)) {
                Text(relation.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    relation.value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.me_relation_remove, relation.name),
                )
            }
        }
    }
}

@Composable
private fun RelationEditor(onEvent: (MyInformationEvent) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    PvotCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.S),
        ) {
            Field(name, { name = it }, stringResource(R.string.me_relation_name), KeyboardType.Text)
            Field(
                value,
                { value = it },
                stringResource(R.string.me_relation_value),
                KeyboardType.Text,
            )
            TextButton(
                onClick = {
                    onEvent(MyInformationEvent.SaveRelation(name, value))
                    if (name.isNotBlank() && value.isNotBlank()) {
                        name = ""
                        value = ""
                    }
                },
            ) {
                Text(stringResource(R.string.me_relation_add))
            }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    keyboard: KeyboardType,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Title(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private const val PROFILE = "profile"
private const val CONTACT = "contact"
