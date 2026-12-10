package com.twkevinzhang.newshub.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Top-bar translation switch, ringed while a translation is on its way. */
@Composable
internal fun TranslationToggleButton(on: Boolean, translating: Boolean, onToggle: () -> Unit) {
    IconToggleButton(checked = on, onCheckedChange = { onToggle() }) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = Icons.Outlined.Translate, contentDescription = "翻譯")
            if (translating) CircularProgressIndicator(Modifier.size(36.dp), strokeWidth = 2.dp)
        }
    }
}
