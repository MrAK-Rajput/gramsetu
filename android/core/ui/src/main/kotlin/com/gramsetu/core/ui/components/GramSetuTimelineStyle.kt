package com.gramsetu.core.ui.components

import androidx.compose.runtime.Immutable

@Immutable
data class GramSetuTimelineStyle(
    val isLast: Boolean = false,
    val isHighlighted: Boolean = false,
)
