package com.ahmety.uygulama.ui.more

/** Yeniden açılınca geri gelecek parçalar: kapatırken açık olanlar; hiçbiri açık değildiyse [first]. */
internal fun partsToRestore(remembered: Set<String>?, first: List<String>): Set<String> =
    remembered?.takeIf { it.isNotEmpty() } ?: first.toSet()
