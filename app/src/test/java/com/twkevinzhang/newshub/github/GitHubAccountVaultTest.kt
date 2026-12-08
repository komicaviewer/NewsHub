package com.twkevinzhang.newshub.github

import com.google.gson.JsonSyntaxException
import java.io.IOException
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubAccountVaultTest {
    @Test fun `unreadable payloads are permanent failures`() {
        assertTrue(isPermanentVaultFailure(AEADBadTagException()))
        assertTrue(isPermanentVaultFailure(IllegalArgumentException()))
        assertTrue(isPermanentVaultFailure(JsonSyntaxException("bad")))
        assertTrue(isPermanentVaultFailure(NullPointerException()))
    }

    @Test fun `keystore hiccups never justify discarding the login`() {
        assertFalse(isPermanentVaultFailure(KeyStoreException()))
        assertFalse(isPermanentVaultFailure(ProviderException()))
        assertFalse(isPermanentVaultFailure(UnrecoverableKeyException()))
        assertFalse(isPermanentVaultFailure(IOException()))
        assertFalse(isPermanentVaultFailure(RuntimeException()))
    }
}
