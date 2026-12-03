package com.jarves.mh.runtime

/** Parses CLI model rows, excluding headings, prose and terminal decoration. */
internal fun parseAntigravityModels(output: String): List<String> {
    val ansi=Regex("\\u001B\\[[0-?]*[ -/]*[@-~]")
    return output.replace(ansi, "").lineSequence().map {it.trim().removePrefix("- ").removePrefix("* ")}
        .mapNotNull {Regex("^([a-z0-9][a-z0-9._-]*[.-][a-z0-9._-]+)(?:\\s+|$)").find(it)?.groupValues?.get(1)}
        .distinct().toList()
}
