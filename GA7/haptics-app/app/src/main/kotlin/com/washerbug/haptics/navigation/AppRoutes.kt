package com.washerbug.haptics.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Home : AppRoute

    @Serializable
    data object Washer : AppRoute

    @Serializable
    data object Dryer : AppRoute

    @Serializable
    data object Manual : AppRoute
}
