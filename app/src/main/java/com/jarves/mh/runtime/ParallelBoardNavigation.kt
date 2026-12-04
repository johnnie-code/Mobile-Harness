package com.jarves.mh.runtime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Navigation only: a notification can open the board, never approve or merge work. */
internal object ParallelBoardNavigation {
    const val EXTRA="open_parallel_board"
    private val mutable=MutableStateFlow(0L)
    val requests=mutable.asStateFlow()
    fun request() {mutable.value=System.nanoTime()}
    fun consume(request: Long) {mutable.compareAndSet(request,0L)}
}
