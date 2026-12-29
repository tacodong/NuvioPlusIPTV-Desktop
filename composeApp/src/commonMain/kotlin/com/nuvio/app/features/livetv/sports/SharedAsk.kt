package com.nuvio.app.features.livetv.sports

import kotlinx.coroutines.CompletableDeferred

/** One request per key at a time: the first to want something asks for it, the others wait for that answer. */
internal class SharedAsk<K, V : Any> {
    private val running = SyncMap<K, CompletableDeferred<V?>>()

    suspend fun ask(key: K, saved: suspend () -> V?, find: suspend () -> V): V {
        while (true) {
            saved()?.let { return it }
            val own = CompletableDeferred<V?>()
            val first = running.getOrPut(key) { own }
            if (first !== own) {
                // Null: whoever asked was stopped (its page closed) before the answer came.
                first.await()?.let { return it }
                continue
            }
            var answer: V? = null
            try {
                return find().also { answer = it }
            } finally {
                running.remove(key)
                own.complete(answer)
            }
        }
    }
}
