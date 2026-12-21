package com.ferlagod.musika.ui.common

import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject
import javax.inject.Singleton

data class UiMessage(
    @StringRes val res: Int,
    val args: List<Any> = emptyList(),
    /** Botón opcional del aviso (p. ej. «Deshacer») y lo que hace al pulsarlo. */
    @StringRes val actionRes: Int? = null,
    val onAction: (() -> Unit)? = null,
)

/** Canal de avisos breves (snackbar) que cualquier ViewModel puede emitir. */
@Singleton
class UiMessages @Inject constructor() {
    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages

    fun post(@StringRes res: Int, vararg args: Any) {
        _messages.tryEmit(UiMessage(res, args.toList()))
    }

    /** Aviso con un botón: [onAction] se ejecuta si el usuario lo pulsa antes de que desaparezca. */
    fun postWithAction(@StringRes res: Int, @StringRes actionRes: Int, onAction: () -> Unit, vararg args: Any) {
        _messages.tryEmit(UiMessage(res, args.toList(), actionRes, onAction))
    }
}
