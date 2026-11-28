package labs.hongducdev.magickit.core.quickshare

import android.Manifest
import android.content.Intent
import dev.bluehouse.bada.protocol.connection.TransferItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickShareCoreTest {

    @Test
    fun shareIntentRouterPrefersStreamOverText() {
        val routed = ShareIntentRouter.route(
            ShareIntent(
                action = Intent.ACTION_SEND,
                streamUri = "content://demo/file.jpg",
                textExtra = "caption",
            ),
        )
        assertEquals(ShareIntentInput.SingleUri("content://demo/file.jpg"), routed)
    }

    @Test
    fun shareIntentRouterHandlesTextAndRejectsBlank() {
        val text = ShareIntentRouter.route(
            ShareIntent(action = Intent.ACTION_SEND, textExtra = "https://example.com/share"),
        )
        assertEquals(ShareIntentInput.Text("https://example.com/share"), text)

        val blank = ShareIntentRouter.route(
            ShareIntent(action = Intent.ACTION_SEND, textExtra = "   "),
        )
        assertNull(blank)
    }

    @Test
    fun sharedTextClassifierDetectsUrlVsPlainText() {
        val url = SharedTextClassifier.classify("  https://github.com/kyujin-cho/Bada  ")
        assertEquals(TransferItem.Text.Kind.URL, url.kind)
        assertEquals("github.com", url.title)

        val plain = SharedTextClassifier.classify("Hello from MagicKit")
        assertEquals(TransferItem.Text.Kind.PLAIN, plain.kind)
        assertEquals("Hello from MagicKit", plain.title)
    }

    @Test
    fun retryPolicyRetriesOnlyPreSecureBootstrapFailures() {
        assertTrue(SendBootstrapRetryPolicy.isRetryableBootstrapFailure("Initial connect failed: ECONNREFUSED"))
        assertTrue(SendBootstrapRetryPolicy.isRetryableBootstrapFailure("Initial handshake timed out after 5000ms"))
        assertFalse(SendBootstrapRetryPolicy.isRetryableBootstrapFailure("Remote peer rejected transfer"))
    }

    @Test
    fun permissionsForApi33IncludeNearbyWifiAndBle() {
        val perms = QuickSharePermissions.requiredPermissions(sdkInt = 33)
        assertTrue(perms.contains(Manifest.permission.NEARBY_WIFI_DEVICES))
        assertTrue(perms.contains(Manifest.permission.BLUETOOTH_SCAN))
        assertTrue(perms.contains(Manifest.permission.BLUETOOTH_ADVERTISE))
        assertTrue(perms.contains(Manifest.permission.BLUETOOTH_CONNECT))
        assertTrue(perms.contains(Manifest.permission.POST_NOTIFICATIONS))
    }
}
