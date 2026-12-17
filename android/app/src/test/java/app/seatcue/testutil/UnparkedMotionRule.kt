package app.seatcue.testutil

import app.seatcue.ui.motion.motionParked
import org.junit.rules.ExternalResource

/** Motion is parked app-wide (MOTION_PARKED); tests of the motion code itself switch it back on for their duration. */
class UnparkedMotionRule : ExternalResource() {
    override fun before() { motionParked = false }
    override fun after() { motionParked = true }
}
