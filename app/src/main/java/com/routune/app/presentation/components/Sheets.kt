package com.routune.app.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.routune.app.R
import com.routune.app.presentation.theme.Space

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutuneSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.xl)
                .padding(bottom = Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.m),
            content = content,
        )
    }
}

/** A question with a clear way forward and a clear way back. */
@Composable
fun ConfirmSheet(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismiss: String = stringResource(R.string.action_cancel),
    isDestructive: Boolean = false,
    onSecondary: () -> Unit = onDismiss,
) {
    RoutuneSheet(onDismiss) {
        SheetHeading(title, text)
        if (isDestructive) {
            SecondaryButton(confirm, onConfirm, Modifier.fillMaxWidth(), isDestructive = true)
        } else {
            PrimaryButton(confirm, onConfirm, Modifier.fillMaxWidth())
        }
        SecondaryButton(dismiss, onSecondary, Modifier.fillMaxWidth())
    }
}

@Composable
fun ColumnScope.SheetHeading(title: String, text: String? = null) {
    Text(
        title,
        Modifier.align(Alignment.CenterHorizontally).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
    )
    if (text != null) {
        Text(
            text,
            Modifier.fillMaxWidth().padding(bottom = Space.s),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun RenameSheet(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    RoutuneSheet(onDismiss) {
        SheetHeading(stringResource(R.string.rename_title))
        RoutuneTextField(name, { name = it }, stringResource(R.string.rename_label), onDone = { onSave(name) })
        PrimaryButton(stringResource(R.string.action_save), { onSave(name) }, Modifier.fillMaxWidth())
    }
}

@Composable
fun RoutuneTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onDone: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(MAX_LENGTH)) },
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = onDone?.let { { it() } }),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
    )
}

private const val MAX_LENGTH = 80
