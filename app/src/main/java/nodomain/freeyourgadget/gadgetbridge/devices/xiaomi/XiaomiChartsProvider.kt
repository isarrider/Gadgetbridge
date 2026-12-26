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
package nodomain.freeyourgadget.gadgetbridge.devices.xiaomi

import android.content.Context
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.charts.DefaultChartsProvider
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummarySimpleEntry
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries.UNIT_NONE
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession
import nodomain.freeyourgadget.gadgetbridge.util.SleepRangeUtils

class XiaomiChartsProvider : DefaultChartsProvider() {
    override fun getDailySleepStats(
        context: Context,
        db: DBHandler,
        device: GBDevice,
        tsStart: Int,
        tsEnd: Int
    ): Map<String, ActivitySummarySimpleEntry> {
        // The same nights as in the sleep chart
        val range = SleepRangeUtils.getSleepRange(tsEnd, SleepRangeUtils.getMode())
        val sessions = device.deviceCoordinator
            .getSleepSessionProvider(device, db.daoSession)
            .getSleepSessionsCenteredIn(range[0], range[1])
        if (sessions.isEmpty()) {
            return emptyMap()
        }
        val movement = getSleepMovement(
            db, device, sessions.minOf { it.startTime }, sessions.maxOf { it.endTime }
        )
        val moments = countRestlessMoments(movement, sessions) ?: return emptyMap()
        return mapOf(
            context.getString(R.string.sleep_restless_moments) to ActivitySummarySimpleEntry(moments, UNIT_NONE)
        )
    }

    override fun supportsSleepMovement(device: GBDevice): Boolean {
        // It comes in the same packets as the heartbeats, and only if the breathing score is on
        return device.deviceCoordinator.supportsHrvMeasurement(device)
    }

    override fun getSleepMovement(db: DBHandler, device: GBDevice, fromMillis: Long, toMillis: Long): Map<Int, Int> {
        return XiaomiManualSampleProvider(device, db.daoSession)
            .getSleepValues(XiaomiManualSampleProvider.TYPE_SLEEP_MOVEMENT, fromMillis, toMillis)
    }

    companion object {
        /** This gives about 30 moments in a normal night. */
        private const val MIN_SECONDS = 10

        /**
         * Counts how often somebody moved for at least 10 seconds of a minute while asleep. Minutes that follow each other
         * count once.
         *
         * @param movement seconds with movement, by minutes since the epoch
         * @return null if there is no data for these sessions
         */
        @JvmStatic
        fun countRestlessMoments(movement: Map<Int, Int>, sessions: List<SleepSession>): Int? {
            val asleep = sessions.flatMap { it.stages }.filter { it.kind != ActivityKind.AWAKE_SLEEP }
            val minutes = movement.filterKeys { minute ->
                val middle = minute * 60_000L + 30_000L
                asleep.any { middle >= it.startTime && middle < it.endTime }
            }
            if (minutes.isEmpty()) {
                return null
            }
            val restless = minutes.filterValues { it >= MIN_SECONDS }.keys
            return restless.count { it - 1 !in restless }
        }
    }
}
