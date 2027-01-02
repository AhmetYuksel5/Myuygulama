package com.ahmety.uygulama.feature.gestures

/** Yeniden açılınca geri gelecek parçalar: kapatırken açık olanlar; hiçbiri açık değildiyse [first]. */
internal fun partsToRestore(remembered: Set<String>?, first: List<String>): Set<String> =
    remembered?.takeIf { it.isNotEmpty() } ?: first.toSet()
