package com.twkevinzhang.newshub

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class App: Application(), ImageLoaderFactory {
    @Inject lateinit var githubRepositoryAccessMonitor: com.twkevinzhang.newshub.github.GitHubRepositoryAccessMonitor

    @Inject
    lateinit var imageLoader: ImageLoader

    override fun newImageLoader() = imageLoader
}
