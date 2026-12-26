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
package nodomain.freeyourgadget.gadgetbridge.util.notifications;

import static org.junit.Assert.assertEquals;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.service.notification.StatusBarNotification;

import org.junit.Test;

import java.util.Set;
import java.util.TreeSet;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class GBProgressNotificationTest extends TestBase {
    private Set<String> getTitles() {
        final NotificationManager manager = (NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);
        final Set<String> titles = new TreeSet<>();
        for (final StatusBarNotification notification : manager.getActiveNotifications()) {
            titles.add(String.valueOf(notification.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE)));
        }
        return titles;
    }

    private GBProgressNotification start(final String title) {
        final GBProgressNotification notification = new GBProgressNotification(getContext(), GB.NOTIFICATION_CHANNEL_ID_TRANSFER, title);
        notification.start(R.string.busy_task_fetch_activity_data, 0);
        return notification;
    }

    @Test
    public void eachDeviceHasItsOwn() {
        final GBProgressNotification a = start("Band A");
        final GBProgressNotification b = start("Band B");
        assertEquals(Set.of("Band A", "Band B"), getTitles());

        // The first one that is done must not remove the other
        a.finish();
        assertEquals(Set.of("Band B"), getTitles());
        b.finish();
        assertEquals(Set.of(), getTitles());
    }

    @Test
    public void withoutCustomTitle() {
        final GBProgressNotification notification = new GBProgressNotification(getContext(), GB.NOTIFICATION_CHANNEL_ID_TRANSFER);
        notification.start(R.string.busy_task_fetch_activity_data, 0);
        assertEquals(Set.of(getContext().getString(R.string.busy_task_fetch_activity_data)), getTitles());
        notification.finish();
    }
}
