package com.personal.albumvault.media

object ImportBatchPlanner {
    const val DEFAULT_RESERVE_BYTES: Long = 200L * 1024L * 1024L

    /**
     * Splits item sizes into ordered index batches that fit within `freeBytes - reserveBytes`.
     * Throws [IllegalArgumentException] if any single item exceeds the usable free space
     * or if there is no headroom left above [reserveBytes].
     */
    fun splitIntoBatches(
        sizesBytes: List<Long>,
        freeBytes: Long,
        reserveBytes: Long = DEFAULT_RESERVE_BYTES,
    ): List<List<Int>> {
        require(freeBytes >= 0L) { "freeBytes must be non-negative: $freeBytes" }
        require(reserveBytes >= 0L) { "reserveBytes must be non-negative: $reserveBytes" }

        if (sizesBytes.isEmpty()) {
            return emptyList()
        }

        val usableBytes = freeBytes - reserveBytes
        if (usableBytes < 0L) {
            throw IllegalArgumentException(
                "Free space ($freeBytes bytes) is below reserve headroom ($reserveBytes bytes)",
            )
        }

        val batches = mutableListOf<List<Int>>()
        var currentBatch = mutableListOf<Int>()
        var currentBatchBytes = 0L

        for ((index, size) in sizesBytes.withIndex()) {
            require(size >= 0L) { "Item size must be non-negative: $size at index $index" }
            if (size > usableBytes) {
                throw IllegalArgumentException(
                    "Item at index $index ($size bytes) exceeds usable free space ($usableBytes bytes)",
                )
            }
            if (currentBatch.isNotEmpty() && size > usableBytes - currentBatchBytes) {
                batches += currentBatch
                currentBatch = mutableListOf()
                currentBatchBytes = 0L
            }
            currentBatch += index
            currentBatchBytes += size
        }

        if (currentBatch.isNotEmpty()) {
            batches += currentBatch
        }

        return batches
    }
}
