package com.twkevinzhang.newshub.ui.boards

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.Source
import com.twkevinzhang.newshub.data.ImageScope
import com.twkevinzhang.newshub.data.SourceAiPreference
import com.twkevinzhang.newshub.data.SourceImageOverrides
import com.twkevinzhang.newshub.data.TranslationDisplay
import com.twkevinzhang.newshub.data.defaultImageQuality
import com.twkevinzhang.newshub.ui.component.TitleMediumText

internal fun imageQualityLabel(quality: ImageQuality): String = when (quality) {
    ImageQuality.THUMBNAIL -> "縮圖"
    ImageQuality.ORIGINAL -> "原圖"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourceImageSettingsSheet(
    source: Source,
    overrides: SourceImageOverrides?,
    onSelect: (ImageScope, ImageQuality?) -> Unit,
    onGalleryUpscaleChange: (Boolean) -> Unit,
    /** Null while AI is not configured; the AI controls are then not shown at all. */
    aiPreference: SourceAiPreference?,
    onListTranslateChange: (Boolean) -> Unit,
    onTranslationDisplayChange: (TranslationDisplay) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            TitleMediumText(
                text = if (aiPreference != null) source.name else "${source.name} 圖片",
                modifier = Modifier.padding(bottom = 8.dp),
            )
            ImageScopeChoices(
                title = "Timeline 圖片",
                scope = ImageScope.TIMELINE,
                source = source,
                selected = overrides?.timeline,
                onSelect = onSelect,
            )
            ImageScopeChoices(
                title = "討論串圖片",
                scope = ImageScope.DETAIL,
                source = source,
                selected = overrides?.detail,
                onSelect = onSelect,
            )
            SwitchSetting(
                label = "小圖放大至螢幕",
                checked = overrides?.upscaleSmallGalleryImages ?: false,
                onCheckedChange = onGalleryUpscaleChange,
            )
            if (aiPreference != null) {
                SwitchSetting(
                    label = "清單翻譯",
                    checked = aiPreference.translateList,
                    onCheckedChange = onListTranslateChange,
                )
                TranslationDisplayChoices(aiPreference.display, onTranslationDisplayChange)
            }
        }
    }
}

@Composable
private fun ImageScopeChoices(
    title: String,
    scope: ImageScope,
    source: Source,
    selected: ImageQuality?,
    onSelect: (ImageScope, ImageQuality?) -> Unit,
) {
    Text(text = title, style = androidx.compose.material3.MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
    val choices = listOf<ImageQuality?>(null, ImageQuality.THUMBNAIL, ImageQuality.ORIGINAL)
    Column(modifier = Modifier.selectableGroup()) {
        choices.forEach { choice ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = choice == selected, role = Role.RadioButton, onClick = { onSelect(scope, choice) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = choice == selected, onClick = null, modifier = Modifier.padding(12.dp))
                Text(
                    text = choice?.let(::imageQualityLabel)
                        ?: "跟隨預設（${imageQualityLabel(source.defaultImageQuality(scope))}）",
                )
            }
        }
    }
}

@Composable
private fun SwitchSetting(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun TranslationDisplayChoices(selected: TranslationDisplay, onSelect: (TranslationDisplay) -> Unit) {
    Text(text = "譯文顯示", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
    Column(modifier = Modifier.selectableGroup()) {
        TranslationDisplay.entries.forEach { choice ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = choice == selected, role = Role.RadioButton, onClick = { onSelect(choice) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = choice == selected, onClick = null, modifier = Modifier.padding(12.dp))
                Text(
                    text = when (choice) {
                        TranslationDisplay.REPLACE -> "取代原文"
                        TranslationDisplay.BILINGUAL -> "雙語對照"
                    },
                )
            }
        }
    }
}
