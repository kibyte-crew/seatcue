package app.seatcue.service

import android.content.pm.ServiceInfo
import android.os.Build

/**
 * The foreground type of both services (AlarmService, WatchService), declared `specialUse` in the manifest. The constant only exists from API 34 and minSdk is
 * 30, so below 34 no type is passed (what [androidx.core.app.ServiceCompat] passes on those versions anyway): the manifest's declaration is what counts there.
 */
internal fun specialUseForegroundType(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
