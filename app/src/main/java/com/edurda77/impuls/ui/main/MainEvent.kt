package com.edurda77.impuls.ui.main

import com.edurda77.impuls.ui.uikit.UiText

sealed interface MainEvent {
    data class OnError(val message: UiText) : MainEvent
}
