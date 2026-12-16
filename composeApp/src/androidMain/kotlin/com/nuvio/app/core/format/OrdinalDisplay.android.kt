package com.nuvio.app.core.format

// The Android public ICU API does not expose rule-based ordinal formatting.
actual fun formatOrdinal(n: Int): String = englishOrdinal(n)
