package com.example.newshub.extension

import com.twkevinzhang.extension_api.IsolatedSourceService
import com.twkevinzhang.extension_api.Source

class ExampleExtensionService : IsolatedSourceService() {
    override val source: Source by lazy(::ExampleSource)
}
