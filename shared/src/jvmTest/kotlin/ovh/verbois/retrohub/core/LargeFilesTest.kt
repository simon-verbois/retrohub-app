package ovh.verbois.retrohub.core

import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class LargeFilesTest {
    private val fs = FakeFileSystem()

    @Test
    fun aFileIsWrittenAndReadBackWholeWithoutBuffering() {
        val path = "/states/state.bin".toPath()
        fs.createDirectories(path.parent!!)
        val data = ByteArray(3 * 1024 * 1024 + 17) { (it * 31).toByte() }
        fs.writeBytes(path, data)
        assertEquals(data.size.toLong(), fs.metadata(path).size)
        assertContentEquals(data, fs.readBytes(path))
    }

    @Test
    fun overwritingAShorterStateLeavesNothingOfTheLongerOne() {
        val path = "/state.bin".toPath()
        fs.writeBytes(path, ByteArray(1000) { 7 })
        fs.writeBytes(path, ByteArray(10) { 9 })
        assertContentEquals(ByteArray(10) { 9 }, fs.readBytes(path))
    }

    @Test
    fun anEmptyFileReadsAsAnEmptyArray() {
        val path = "/empty.bin".toPath()
        fs.writeBytes(path, ByteArray(0))
        assertEquals(0, fs.readBytes(path).size)
    }
}
