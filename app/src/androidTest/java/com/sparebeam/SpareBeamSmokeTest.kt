package com.sparebeam

import android.net.Uri
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sparebeam.storage.ImportedMediaStore
import com.sparebeam.storage.SharedFolders
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import com.sparebeam.server.MediaServerService
import java.net.Socket
import java.net.URI
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpareBeamSmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun userCanCreatePrivateFolderFromHomeScreen() {
        composeRule.onNodeWithText("SpareBeam").assertIsDisplayed()
        composeRule.onNodeWithText("Create folder").performClick()
        composeRule.onNodeWithText("Folder name").performTextInput("CI smoke folder")
        composeRule.onNodeWithText("Create").performClick()
        composeRule.onNodeWithText("CI smoke folder").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("0 items · On this phone").assertIsDisplayed()
    }

    @Test
    fun startsServerOnWifiAndServesHomePage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val address = MediaServerService.address(context)
        assertNotNull("The Wi-Fi address must be readable on the test device", address)
        try {
            context.startForegroundService(Intent(context, MediaServerService::class.java).setAction(MediaServerService.ACTION_START))
            composeRule.waitUntil(10_000) {
                MediaServerService.running.value || MediaServerService.errorMessage.value != null
            }
            assertTrue(MediaServerService.errorMessage.value, MediaServerService.running.value)
            composeRule.onNodeWithText("Stop server").assertIsDisplayed()
            val uri = URI(address!!)
            Socket().use { socket ->
                socket.connect(java.net.InetSocketAddress(uri.host, uri.port), 5_000)
                socket.soTimeout = 5_000
                socket.getOutputStream().write("GET / HTTP/1.1\r\nHost: ${uri.host}:${uri.port}\r\nConnection: close\r\n\r\n".toByteArray())
                val status = socket.getInputStream().bufferedReader().readLine()
                assertTrue("Unexpected response: $status", status.startsWith("HTTP/1.1 200"))
            }
        } finally {
            context.startService(Intent(context, MediaServerService::class.java).setAction(MediaServerService.ACTION_STOP))
            composeRule.waitUntil(5_000) { !MediaServerService.running.value }
        }
    }

    @Test
    fun copiesOnlyIntoPrivateFolderAndRejectsEscapingPaths() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = "import-test-${System.currentTimeMillis()}"
        assertEquals(folder, ImportedMediaStore.createFolder(context, folder))
        val source = File(context.cacheDir, "smoke-${System.currentTimeMillis()}.jpg")
        source.writeBytes(byteArrayOf(1, 2, 3, 4))

        val result = ImportedMediaStore.copyInto(context, folder, listOf(Uri.fromFile(source)))
        assertEquals(1, result.copied)
        val copied = ImportedMediaStore.fileForRequest(context, "$folder/${source.name}")
        assertNotNull(copied)
        assertEquals(source.readBytes().toList(), copied!!.readBytes().toList())
        assertNull(ImportedMediaStore.fileForRequest(context, "$folder/../../shared/secret.jpg"))
    }

    @Test
    fun concurrentImportsKeepBothFilesAndListPrefixedMedia() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val testId = UUID.randomUUID().toString()
        val folder = "parallel-$testId"
        assertEquals(folder, ImportedMediaStore.createFolder(context, folder))
        val sourceRoot = File(context.cacheDir, "source-$testId")
        val sources = listOf("first", "second").map { contents ->
            File(File(sourceRoot, contents).apply { mkdirs() }, "sparebeam-import-trip.jpg").apply { writeText(contents) }
        }
        val destination = File(ImportedMediaStore.root(context), folder)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val go = CountDownLatch(1)
            val copies = sources.map { source ->
                pool.submit<Int> {
                    go.await()
                    ImportedMediaStore.copyInto(context, folder, listOf(Uri.fromFile(source))).copied
                }
            }
            go.countDown()
            copies.forEach { assertEquals(1, it.get(10, TimeUnit.SECONDS).toInt()) }
            // Match a leftover file from an interrupted import on an older app version.
            val unfinished = File(destination, "sparebeam-import-123.tmp").apply { writeText("incomplete") }
            assertNull(ImportedMediaStore.fileForRequest(context, "$folder/${unfinished.name}"))
            val published = ImportedMediaStore.files(context).filter { it.first.parentFile == destination }
            assertEquals(setOf("sparebeam-import-trip.jpg", "sparebeam-import-trip (2).jpg"), published.map { it.first.name }.toSet())
            assertEquals(setOf("first", "second"), published.map { it.first.readText() }.toSet())
            assertEquals(2, ImportedMediaStore.folders(context).single { it.name == folder }.fileCount)
        } finally {
            pool.shutdownNow()
            sourceRoot.deleteRecursively()
            destination.deleteRecursively()
        }
    }

    @Test
    fun linkedFolderIdentitySurvivesReorderingAndExpiresWhenUnlinked() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val testId = UUID.randomUUID().toString()
        val root = Uri.parse("content://sparebeam.fixture/tree/b-$testId")
        val preceding = Uri.parse("content://sparebeam.fixture/tree/a-$testId")
        try {
            SharedFolders.add(context, root)
            val originalId = SharedFolders.linkId(root)
            SharedFolders.add(context, preceding)
            assertEquals(root, SharedFolders.findByLinkId(context, originalId))
            SharedFolders.remove(context, root)
            assertNull(SharedFolders.findByLinkId(context, originalId))
        } finally {
            SharedFolders.remove(context, root)
            SharedFolders.remove(context, preceding)
        }
    }
}
