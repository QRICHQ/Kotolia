package com.siulyn.kotolia.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.siulyn.kotolia.R

@Composable
internal fun translationTargets() = linkedMapOf(
    "zh-CN" to stringResource(R.string.chinese_simplified),
    "zh-TW" to stringResource(R.string.chinese_traditional),
    "ja" to stringResource(R.string.target_japanese),
    "en" to stringResource(R.string.target_english),
    "ko" to stringResource(R.string.korean),
)
