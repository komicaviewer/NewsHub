package com.example.newshub.extension

import tw.kevinzhang.extension_api.IsolatedSourceService
import tw.kevinzhang.extension_api.Source

class ExampleExtensionService : IsolatedSourceService() {
    override val source: Source by lazy(::ExampleSource)
}
