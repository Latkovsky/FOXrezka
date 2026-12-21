package com.latkovsky.rezka

internal fun compareVersionNames(left: String, right: String): Int {
    val leftParts = Regex("\\d+").findAll(left).map { it.value.toInt() }.toList()
    val rightParts = Regex("\\d+").findAll(right).map { it.value.toInt() }.toList()
    for (index in 0 until maxOf(leftParts.size, rightParts.size)) {
        val comparison = (leftParts.getOrElse(index) { 0 }).compareTo(rightParts.getOrElse(index) { 0 })
        if (comparison != 0) return comparison
    }
    return 0
}
