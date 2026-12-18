package app.seatcue.alert

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Opens the booking page (the BookMyShow app if installed, else the browser). False when nothing on the phone can open it. */
fun openBooking(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    return try { context.startActivity(intent); true } catch (_: ActivityNotFoundException) { false }
}
