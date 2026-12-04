package com.jarves.mh.runtime

internal enum class ParallelReviewAction(val label: String) {
    DIFF("Reading changes…"), COMMIT("Committing task files…"), PREPARE_MERGE("Preparing an uncommitted merge…"),
    FINISH_MERGE("Committing the reviewed merge…"), ABORT_MERGE("Aborting the pending merge…")
}
internal data class ParallelReviewState(
    val busy: Boolean=false,val operation: String="",val taskId: String="",val detail: String="",val error: String="",val mergeTaskId: String?=null,
)
