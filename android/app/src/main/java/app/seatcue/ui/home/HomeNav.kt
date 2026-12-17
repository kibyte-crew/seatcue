package app.seatcue.ui.home

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Routes

fun NavGraphBuilder.homeScreen(nav: NavController, graph: AppGraph) {
    composable(Routes.HOME) { entry ->
        // Alert details sends the alert it wants deleted back here, so the delete (and its undo) is Home's.
        val deleteRequest by entry.savedStateHandle.getStateFlow<Long?>(Routes.DELETE_RESULT, null).collectAsState()
        HomeScreen(
            onOpenAlert = { nav.navigate(Routes.match(it)) }, onOpenDetails = { nav.navigate(Routes.alert(it)) },
            deleteRequest = deleteRequest, onDeleteRequestHandled = { entry.savedStateHandle[Routes.DELETE_RESULT] = null }, onCreate = { nav.navigate(Routes.CREATE) },
            onOpenSetup = { nav.navigate(Routes.SETUP) }, onOpenSettings = { nav.navigate(Routes.SETTINGS) },
        )
    }
}
