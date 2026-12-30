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
package nodomain.freeyourgadget.gadgetbridge.update

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.appcompat.graphics.drawable.DrawerArrowDrawable
import nodomain.freeyourgadget.gadgetbridge.R

/** FOR THIS FORK ONLY: the menu button, with a green dot if there is a newer build. */
class BadgedDrawerArrowDrawable(context: Context) : DrawerArrowDrawable(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.fork_update_dot) }
    private val radius = 4 * context.resources.displayMetrics.density

    var showsDot = false
        set(value) {
            field = value
            invalidateSelf()
        }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        if (showsDot) {
            // Inside of the icon, so that it isn't cut off
            canvas.drawCircle(bounds.right - radius, bounds.top + radius, radius, paint)
        }
    }
}
