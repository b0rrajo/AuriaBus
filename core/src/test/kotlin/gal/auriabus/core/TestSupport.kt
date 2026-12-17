package gal.auriabus.core

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/** Ejecuta un bloque suspend que nunca se suspende de verdad (los dobles de test son síncronos). */
fun <T> runSuspend(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

fun resource(name: String): String =
    checkNotNull(object {}.javaClass.classLoader.getResource(name)) { "falta el recurso $name" }.readText()
