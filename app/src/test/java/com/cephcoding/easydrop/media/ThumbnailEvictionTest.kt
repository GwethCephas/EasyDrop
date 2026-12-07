package com.cephcoding.easydrop.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailEvictionTest {

    @Test
    fun `nothing is evicted when total size is within budget`() {
        val files = listOf(
            FileMeta("a.jpg", sizeBytes = 100, lastModified = 1L),
            FileMeta("b.jpg", sizeBytes = 100, lastModified = 2L)
        )
        assertTrue(filesToEvict(files, budgetBytes = 1000).isEmpty())
    }

    @Test
    fun `nothing is evicted when total size exactly equals the budget`() {
        val files = listOf(FileMeta("a.jpg", sizeBytes = 500, lastModified = 1L))
        assertTrue(filesToEvict(files, budgetBytes = 500).isEmpty())
    }

    @Test
    fun `oldest file is evicted first when over budget`() {
        val oldest = FileMeta("old.jpg", sizeBytes = 100, lastModified = 1L)
        val newer = FileMeta("new.jpg", sizeBytes = 100, lastModified = 2L)
        val result = filesToEvict(listOf(newer, oldest), budgetBytes = 100)
        assertEquals(listOf(oldest), result)
    }

    @Test
    fun `eviction stops as soon as remaining size fits the budget`() {
        val oldest = FileMeta("a.jpg", sizeBytes = 50, lastModified = 1L)
        val middle = FileMeta("b.jpg", sizeBytes = 50, lastModified = 2L)
        val newest = FileMeta("c.jpg", sizeBytes = 50, lastModified = 3L)
        // total 150, budget 100 -> evicting just "a" brings remaining to 100, which fits
        val result = filesToEvict(listOf(newest, middle, oldest), budgetBytes = 100)
        assertEquals(listOf(oldest), result)
    }

    @Test
    fun `every file is evicted when even the single oldest exceeds the budget`() {
        val files = listOf(
            FileMeta("a.jpg", sizeBytes = 200, lastModified = 1L),
            FileMeta("b.jpg", sizeBytes = 200, lastModified = 2L)
        )
        val result = filesToEvict(files, budgetBytes = 100)
        assertEquals(files.sortedBy { it.lastModified }, result)
    }

    @Test
    fun `empty file list evicts nothing`() {
        assertTrue(filesToEvict(emptyList(), budgetBytes = 100).isEmpty())
    }
}
