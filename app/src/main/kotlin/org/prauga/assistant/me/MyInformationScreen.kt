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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prauga.pvot.designsystem.components.PvotBottomSheet
import com.prauga.pvot.designsystem.components.PvotDialog
import com.prauga.pvot.designsystem.components.PvotDialogAction
import com.prauga.pvot.designsystem.components.PvotDialogActionStyle
import com.prauga.pvot.designsystem.components.list.PvotLetterTile
import com.prauga.pvot.designsystem.components.list.PvotListGroup
import com.prauga.pvot.designsystem.components.list.PvotListRow
import com.prauga.pvot.designsystem.components.list.PvotPreferenceRow
import com.prauga.pvot.designsystem.navigation.PvotTopBar
import com.prauga.pvot.designsystem.theme.PvotSpacing
import org.prauga.assistant.R
import org.prauga.assistant.context.MyCard
import org.prauga.assistant.context.MyInformation
import org.prauga.assistant.ui.GroupNote
import org.prauga.assistant.ui.destructiveRowColors

/** Which part of the user's information a sheet is editing. */
private enum class Editing {
    NAME,
    PHONE,
    EMAIL,
    RELATION,
}

@Composable
fun MyInformationScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyInformationViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var notice by rememberSaveable { mutableStateOf<MyInformationNotice?>(null) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Editing?>(null) }
    val onEvent = viewModel::onEvent
    LaunchedEffect(viewModel) { viewModel.notice.collect { notice = it } }
    Column(modifier.fillMaxSize()) {
        PvotTopBar(title = stringResource(R.string.me_title), onBack = onBack, backdrop = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.L),
        ) {
            item(key = "header") { Header(state.card.name) }
            item(key = "card") { Card(state.card, onEvent) { editing = it } }
            item(key = "relations") { Relations(state, onEvent) { editing = Editing.RELATION } }
            if (!state.isEmpty) {
                item(key = "clear") {
                    PvotListGroup {
                        item {
                            PvotListRow(
                                title = stringResource(R.string.me_clear),
                                onClick = { clearing = true },
                                colors = destructiveRowColors(),
                            )
                        }
                    }
                }
            }
        }
    }
    Editor(editing, state.card, onEvent) { editing = null }
    Notice(notice) { notice = null }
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
                onEvent(MyInformationEvent.Clear)
                clearing = false
            },
            style = PvotDialogActionStyle.Destructive,
        )
        PvotDialogAction(stringResource(R.string.model_cancel), { clearing = false })
    }
}

@Composable
private fun Header(name: String) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PvotSpacing.M),
    ) {
        PvotLetterTile(name.ifBlank { "?" }, size = TILE)
        Text(
            name.ifBlank { stringResource(R.string.me_no_name) },
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.me_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Card(card: MyCard, onEvent: (MyInformationEvent) -> Unit, onEdit: (Editing) -> Unit) {
    val fromContacts = rememberContactsFill(onEvent)
    val notSet = stringResource(R.string.me_not_set)
    PvotListGroup(title = stringResource(R.string.me_card_title)) {
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.me_field_name),
                value = card.name.ifBlank { notSet },
                onClick = { onEdit(Editing.NAME) },
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.me_field_phone),
                value = card.phone.ifBlank { notSet },
                onClick = { onEdit(Editing.PHONE) },
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.me_field_email),
                value = card.email.ifBlank { notSet },
                onClick = { onEdit(Editing.EMAIL) },
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.me_use_profile),
                onClick = { fromContacts(PROFILE) },
            )
        }
        item {
            PvotPreferenceRow(
                title = stringResource(R.string.me_use_contact),
                onClick = { fromContacts(CONTACT) },
            )
        }
    }
}

/** Fills the card from the user's profile or a contact, asking to read contacts first. */
@Composable
private fun rememberContactsFill(onEvent: (MyInformationEvent) -> Unit): (String) -> Unit {
    val context = LocalContext.current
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
    return { action ->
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
}

@Composable
private fun Relations(
    state: MyInformation,
    onEvent: (MyInformationEvent) -> Unit,
    onAdd: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.S)) {
        PvotListGroup(title = stringResource(R.string.me_relations_title)) {
            state.relations.forEach { relation ->
                item {
                    PvotListRow(
                        title = relation.name,
                        supportingText = relation.value,
                        leading = { PvotLetterTile(relation.name) },
                        trailing = {
                            IconButton(
                                onClick = {
                                    onEvent(MyInformationEvent.RemoveRelation(relation.name))
                                },
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_delete),
                                    stringResource(R.string.me_relation_remove, relation.name),
                                )
                            }
                        },
                    )
                }
            }
            item {
                PvotPreferenceRow(
                    title = stringResource(R.string.me_relation_add_row),
                    onClick = onAdd,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    showChevron = false,
                )
            }
        }
        GroupNote(stringResource(R.string.me_relations_hint))
    }
}

@Composable
private fun Editor(
    editing: Editing?,
    card: MyCard,
    onEvent: (MyInformationEvent) -> Unit,
    onDone: () -> Unit,
) {
    val title =
        when (editing) {
            Editing.NAME -> stringResource(R.string.me_field_name)
            Editing.PHONE -> stringResource(R.string.me_field_phone)
            Editing.EMAIL -> stringResource(R.string.me_field_email)
            Editing.RELATION -> stringResource(R.string.me_relation_add_row)
            null -> null
        }
    PvotBottomSheet(visible = editing != null, onDismissRequest = onDone, title = title) {
        Column(
            Modifier.fillMaxWidth().padding(PvotSpacing.L),
            verticalArrangement = Arrangement.spacedBy(PvotSpacing.M),
        ) {
            when (editing) {
                Editing.RELATION -> RelationFields(onEvent, onDone)
                null -> Unit
                else -> CardField(editing, card, onEvent, onDone)
            }
        }
    }
}

@Composable
private fun CardField(
    editing: Editing,
    card: MyCard,
    onEvent: (MyInformationEvent) -> Unit,
    onDone: () -> Unit,
) {
    val initial =
        when (editing) {
            Editing.PHONE -> card.phone
            Editing.EMAIL -> card.email
            else -> card.name
        }
    var value by rememberSaveable(editing) { mutableStateOf(initial) }
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.M)) {
        Field(
            value,
            { value = it },
            stringResource(
                when (editing) {
                    Editing.PHONE -> R.string.me_field_phone
                    Editing.EMAIL -> R.string.me_field_email
                    else -> R.string.me_field_name
                },
            ),
            when (editing) {
                Editing.PHONE -> KeyboardType.Phone
                Editing.EMAIL -> KeyboardType.Email
                else -> KeyboardType.Text
            },
        )
        Button(
            onClick = {
                val updated =
                    when (editing) {
                        Editing.PHONE -> card.copy(phone = value.trim())
                        Editing.EMAIL -> card.copy(email = value.trim())
                        else -> card.copy(name = value.trim())
                    }
                onEvent(MyInformationEvent.SaveCard(updated))
                onDone()
            },
            enabled = value != initial,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.me_save))
        }
    }
}

@Composable
private fun RelationFields(onEvent: (MyInformationEvent) -> Unit, onDone: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(PvotSpacing.M)) {
        Field(name, { name = it }, stringResource(R.string.me_relation_name), KeyboardType.Text)
        Field(value, { value = it }, stringResource(R.string.me_relation_value), KeyboardType.Text)
        Button(
            onClick = {
                onEvent(MyInformationEvent.SaveRelation(name, value))
                onDone()
            },
            enabled = name.isNotBlank() && value.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.me_relation_add))
        }
    }
}

@Composable
private fun Notice(notice: MyInformationNotice?, onDismiss: () -> Unit) {
    PvotDialog(
        visible = notice != null,
        onDismissRequest = onDismiss,
        title =
            when (notice) {
                MyInformationNotice.NO_CARD -> stringResource(R.string.me_no_card)
                MyInformationNotice.RELATION_INCOMPLETE ->
                    stringResource(R.string.me_relation_incomplete)
                null -> null
            },
    ) {
        PvotDialogAction(stringResource(R.string.dismiss), onDismiss)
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

private const val PROFILE = "profile"
private const val CONTACT = "contact"
private val TILE = 72.dp
