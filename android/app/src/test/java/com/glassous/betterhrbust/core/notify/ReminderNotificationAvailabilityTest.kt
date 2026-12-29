package com.glassous.betterhrbust.core.notify

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderNotificationAvailabilityTest {
    @Test fun appBlockedSuppressesReminderDespiteEnabledChannel() {
        assertFalse(isReminderNotificationAllowed(false, NotificationManager.IMPORTANCE_DEFAULT))
    }

    @Test fun blockedChannelSuppressesReminderDespiteEnabledApp() {
        assertFalse(isReminderNotificationAllowed(true, NotificationManager.IMPORTANCE_NONE))
    }

    @Test fun unavailableChannelSuppressesReminder() {
        assertFalse(isReminderNotificationAllowed(true, null))
    }

    @Test fun defaultAndSilentChannelsRemainUsable() {
        assertTrue(isReminderNotificationAllowed(true, NotificationManager.IMPORTANCE_DEFAULT))
        assertTrue(isReminderNotificationAllowed(true, NotificationManager.IMPORTANCE_LOW))
        assertTrue(isReminderNotificationAllowed(true, NotificationManager.IMPORTANCE_MIN))
    }
}
