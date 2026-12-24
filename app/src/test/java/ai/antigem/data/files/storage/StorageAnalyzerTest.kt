package ai.antigem.data.files.storage

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class StorageAnalyzerTest {
    @Test fun windowsPathsRoundTripOnAndroid() {
        val names = HostPaths(true)
        for (path in listOf("C:/", "C:/Photos and videos/été.jpg", "//desk/share/photo.png")) {
            val file = names.file(path)
            assertEquals(path, names.path(file))
            assertEquals(path.replace('/', '\\'), names.native(file))
            assertEquals(file, names.file(names.native(file)))
        }
        val unix = HostPaths(false)
        assertEquals("/home/one\\two", unix.path(unix.file("/home/one\\two")))
    }

    @Test fun replacedScanClosesBeforeLatestStarts() = runBlocking {
        val gate = ScanGate()
        val release = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            gate.run {
                try {
                    events += "open"
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { release.await() }
                    events += "closed"
                }
            }
        }
        val waiting = launch(start = CoroutineStart.UNDISPATCHED) { gate.run { events += "obsolete" } }
        val last = launch(start = CoroutineStart.UNDISPATCHED) { gate.run { events += "latest" } }
        assertEquals(listOf("open"), events)
        release.complete(Unit)
        joinAll(first, waiting, last)
        assertTrue(first.isCancelled)
        assertTrue(waiting.isCancelled)
        assertEquals(listOf("open", "closed", "latest"), events)
    }

    @Test fun cancellationReleasesGateAndIdleWorkCannotInterrupt() = runBlocking {
        val gate = ScanGate()
        val active = launch(start = CoroutineStart.UNDISPATCHED) { gate.run { awaitCancellation() } }
        val idle = launch(start = CoroutineStart.UNDISPATCHED) { gate.run(background = true) { fail() } }
        idle.join()
        assertTrue(idle.isCancelled)
        assertTrue(active.isActive)
        active.cancelAndJoin()
        assertEquals(42, gate.run { 42 })
    }

    @Test fun rankedListsRetainOnlyLargestItems() {
        val top = Largest(3)
        repeat(50_000) { top.add(SpaceItem(File("item-$it"), it.toLong(), false)) }
        top.add(SpaceItem(File("large"), 12_000_000_000, false))
        assertEquals(listOf(12_000_000_000L, 49_999L, 49_998L), top.sorted().map { it.bytes })
    }

    @Test fun termuxIsolation() {
        val local = StorageLocation(File("/app/files"), "local", true)
        assertTrue(local.includes(File("/app/files/usr/bin/sh")))
        assertTrue(local.removable(File("/app/files/home/projects/app/node_modules")))
        for (rel in listOf("", "home", "home/projects", "usr", "usr/bin/sh", "home/.ssh/id",
            "home/.antigem_bridge/checkpoints", "home/../usr", "home/.", "home/..", "home2/file", ".antigem-recycle/a")) {
            assertFalse(rel, local.removable(File(local.root, rel)))
        }
        assertFalse(local.includes(File("/app/files/cache")))
        assertFalse(local.includes(File("/app/files/home/../../shared_prefs")))
    }

    @Test fun sharedStorageIsolation() {
        val card = StorageLocation(File("/storage/123"), "card")
        assertTrue(card.removable(File("/storage/123/DCIM/Camera/movie.mp4")))
        assertTrue(card.removable(File("/storage/123/Android/media/photos")))
        for (path in listOf("/storage/123", "/storage/1234/file", "/storage/123/../card",
            "/storage/123/Android", "/storage/123/Android/obb/file", "/storage/123/android/DATA/app",
            "/storage/123/.antigem-recycle/whatever")) {
            assertFalse(path, card.removable(File(path)))
        }
    }
}
