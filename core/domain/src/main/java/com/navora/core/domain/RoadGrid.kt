package com.navora.core.domain

import kotlin.math.abs
import kotlin.math.floor

/**
 * Finds roads near a place without a spatial index, which Android's SQLite does not promise. The map is cut into
 * squares of 0.01 degrees, about 1.1 km. A key packs a square and a segment into one number, so all segments
 * in a square are one range of the table's primary key.
 */
object RoadGrid {
    const val MAX_SEGMENT_ID = (1L shl 24) - 1
    private const val CELLS_PER_DEGREE = 100
    private const val COLUMNS = 360L * CELLS_PER_DEGREE

    fun row(latitude: Double): Int = floor((latitude + 90) * CELLS_PER_DEGREE).toInt()
    fun column(longitude: Double): Int = floor((longitude + 180) * CELLS_PER_DEGREE).toInt()

    fun key(row: Int, column: Int, segmentId: Long): Long {
        require(segmentId in 0..MAX_SEGMENT_ID)
        return (row * COLUMNS + column shl 24) or segmentId
    }

    /** Keys of every segment in the square around a place and its eight neighbours, one range for each row. */
    fun rangesAround(latitude: Double, longitude: Double): List<LongRange> {
        val column = column(longitude)
        return (row(latitude) - 1..row(latitude) + 1).map { key(it, column - 1, 0)..key(it, column + 1, MAX_SEGMENT_ID) }
    }

    /** Whether [other] lies in the square around a place or one of its eight neighbours. */
    fun isAround(latitude: Double, longitude: Double, other: GeoPoint): Boolean =
        abs(row(other.latitude) - row(latitude)) <= 1 && abs(column(other.longitude) - column(longitude)) <= 1

    /** Every square the box around a line touches. Segments are short, so few squares are included needlessly. */
    fun keysFor(line: List<GeoPoint>, segmentId: Long): List<Long> {
        val rows = row(line.minOf { it.latitude })..row(line.maxOf { it.latitude })
        val columns = column(line.minOf { it.longitude })..column(line.maxOf { it.longitude })
        return rows.flatMap { row -> columns.map { key(row, it, segmentId) } }
    }
}
