package com.twkevinzhang.newshub.ui.boards

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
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
import com.twkevinzhang.newshub.data.SourceImageOverrides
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
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            TitleMediumText(text = "${source.name} 圖片", modifier = Modifier.padding(bottom = 8.dp))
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
            val upscale = overrides?.upscaleSmallGalleryImages ?: false
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .toggleable(value = upscale, role = Role.Switch, onValueChange = onGalleryUpscaleChange)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "小圖放大至螢幕",
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = upscale, onCheckedChange = null)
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
