package com.darmix.darmixstudio.ui.components

data class TimelineView(val start: Long, val length: Long) {
    val end: Long get() = start + length
}
