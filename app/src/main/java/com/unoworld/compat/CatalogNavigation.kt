package com.unoworld.compat

enum class BackAction { COLLAPSE, CLEAR, BRANDS, HOME, EXIT }

fun backAction(screen: String, filter: String, expanded: Boolean) = when {
    screen == "home" -> BackAction.EXIT
    expanded -> BackAction.COLLAPSE
    filter.isNotEmpty() -> BackAction.CLEAR
    screen == "models" -> BackAction.BRANDS
    else -> BackAction.HOME
}

fun needsCatalog(local: Long, server: Long) = local <= 0 || server > local
