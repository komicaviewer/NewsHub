package com.twkevinzhang.newshub.ui.savedposts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.twkevinzhang.data.SavedPostRepository
import com.twkevinzhang.extension_loader.ExtensionLoader
import com.twkevinzhang.newshub.data.ImageScope
import com.twkevinzhang.newshub.data.PreferenceStore
import com.twkevinzhang.newshub.data.TimelineDisplayMode
import com.twkevinzhang.newshub.data.originalImageSourceIds
import javax.inject.Inject

@HiltViewModel
class SavedPostsViewModel @Inject constructor(
    private val repository: SavedPostRepository,
    extensionLoader: ExtensionLoader,
    preferenceStore: PreferenceStore,
) : ViewModel() {
    val savedPosts = repository.observeSavedPosts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val rawImageSourceIds: StateFlow<Set<String>> =
        combine(extensionLoader.sourcesFlow, preferenceStore.sourceImageOverrides) { sources, overrides ->
            originalImageSourceIds(sources, overrides, ImageScope.TIMELINE)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val timelineDisplayMode: StateFlow<TimelineDisplayMode> = preferenceStore.observable
        .map { it.timelineDisplayMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimelineDisplayMode.COMPACT)

    fun deleteAll() {
        viewModelScope.launch {
            repository.deleteAllSavedPosts()
        }
    }
}
