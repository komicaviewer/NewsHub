package com.twkevinzhang.extension_loader

import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.twkevinzhang.extension_api.IHostBroker
import com.twkevinzhang.extension_api.SourceFailureCode
import com.twkevinzhang.extension_api.SourceFailureException

@RunWith(RobolectricTestRunner::class)
class RemoteSourceConnectionTest {
    private val component = ComponentName("tw.example.extension", "tw.example.extension.Service")
    private var revocations = 0
    private val connection = RemoteSourceConnection(
        ApplicationProvider.getApplicationContext(),
        ExtensionDescriptor(
            packageName = component.packageName,
            serviceClassName = component.className,
            processName = ":source_example",
            sourceId = "example",
            name = "Example",
            lang = "en",
            baseUrl = "https://example.com",
            protocol = 1,
        ),
    ) { revocations++ }

    @Test fun `process death keeps the broker so the automatic rebind can still reach the network`() {
        connection.onServiceDisconnected(component)

        assertEquals(0, revocations)
    }

    @Test fun `terminal binding loss revokes the broker`() {
        connection.onBindingDied(component)
        connection.onNullBinding(component)

        assertEquals(2, revocations)
    }

    @Test fun `service that never reconnects fails as a timeout instead of a silent cancellation`() = runTest {
        try {
            connection.runtimeDescriptor(IHostBroker.Default())
            fail("expected a timeout failure")
        } catch (error: SourceFailureException) {
            assertEquals(SourceFailureCode.TIMED_OUT, error.failure.code)
        }
    }
}
