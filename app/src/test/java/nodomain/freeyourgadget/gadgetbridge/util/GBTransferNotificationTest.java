/*  Copyright (C) 2026 isarrider

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.util;

import static org.junit.Assert.assertEquals;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.service.notification.StatusBarNotification;

import org.junit.Test;

import java.util.Map;
import java.util.TreeMap;

import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class GBTransferNotificationTest extends TestBase {
    /** @return the title and the text of each notification, by its tag */
    private Map<String, String> getNotifications() {
        final NotificationManager manager = (NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);
        final Map<String, String> notifications = new TreeMap<>();
        for (final StatusBarNotification notification : manager.getActiveNotifications()) {
            if (notification.getId() == GB.NOTIFICATION_ID_TRANSFER) {
                notifications.put(
                        String.valueOf(notification.getTag()),
                        notification.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE) + ": "
                                + notification.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT)
                );
            }
        }
        return notifications;
    }

    @Test
    public void transfersWithDifferentTags_haveTheirOwnNotification() {
        GB.updateTransferNotification("A", "Band A", "1 of 2 files", true, 50, getContext());
        GB.updateTransferNotification("B", "Band B", "1 of 4 files", true, 25, getContext());
        GB.updateTransferNotification("Others", "text", true, 10, getContext());
        assertEquals(Map.of("A", "Band A: 1 of 2 files", "B", "Band B: 1 of 4 files", "null", "Others: text"), getNotifications());

        // An update replaces only its own
        GB.updateTransferNotification("B", "Band B", "2 of 4 files", true, 50, getContext());
        assertEquals("Band A: 1 of 2 files", getNotifications().get("A"));
        assertEquals("Band B: 2 of 4 files", getNotifications().get("B"));

        // The first one that is done must not remove the others
        GB.updateTransferNotification("A", null, "", false, 100, getContext());
        assertEquals(Map.of("B", "Band B: 2 of 4 files", "null", "Others: text"), getNotifications());

        GB.updateTransferNotification(null, "", false, 100, getContext());
        assertEquals(Map.of("B", "Band B: 2 of 4 files"), getNotifications());
    }
}
