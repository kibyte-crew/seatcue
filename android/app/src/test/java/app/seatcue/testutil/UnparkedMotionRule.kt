package app.seatcue.testutil

import app.seatcue.ui.motion.MOTION_PARKED
import app.seatcue.ui.motion.motionParked
import org.junit.rules.ExternalResource

/** Tests of the motion code itself switch motion on for their duration, then restore the app-wide MOTION_PARKED. */
class UnparkedMotionRule : ExternalResource() {
    override fun before() { motionParked = false }
    override fun after() { motionParked = MOTION_PARKED }
}
