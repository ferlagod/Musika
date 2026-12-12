package com.ferlagod.musika.ui.common

import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject
import javax.inject.Singleton

data class UiMessage(@StringRes val res: Int, val args: List<Any> = emptyList())

/** Canal de avisos breves (snackbar) que cualquier ViewModel puede emitir. */
@Singleton
class UiMessages @Inject constructor() {
    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages

    fun post(@StringRes res: Int, vararg args: Any) {
        _messages.tryEmit(UiMessage(res, args.toList()))
    }
}
