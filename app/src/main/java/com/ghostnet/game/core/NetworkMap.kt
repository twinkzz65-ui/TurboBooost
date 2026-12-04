package com.ghostnet.game.core

/** Узел «Карты сети»: что игрок знает о цели прямо сейчас. */
data class MapNode(
    val id: String,
    val name: String,
    val category: String,
    val defense: Int,
    val effectiveDefense: Int,
    val budgetLeft: Int,
    val budget: Int,
    val counters: List<String>,
    val alert: Boolean,
    val looted: Boolean,
    val evidencePercent: Int,
    val caseText: String?,
    val scanned: Boolean
)

data class RivalView(val name: String, val strength: Int, val grudge: Int, val status: String, val goal: String)

data class NetworkMap(val nodes: List<MapNode>, val rivals: List<RivalView>, val tick: Long)
