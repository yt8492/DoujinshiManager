package com.yt8492.doujinshimanager.ui.circledetail

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yt8492.doujinshimanager.database.Database
import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.CircleId
import com.yt8492.doujinshimanager.shared.domain.model.Doujinshi
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiId
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSearchResult
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSearchSpec
import com.yt8492.doujinshimanager.shared.domain.repository.CircleRepository
import com.yt8492.doujinshimanager.shared.domain.repository.DoujinshiRepository
import com.yt8492.doujinshimanager.shared.infra.repository.CircleRepositoryImpl
import com.yt8492.doujinshimanager.shared.infra.repository.DoujinshiRepositoryImpl
import com.yt8492.doujinshimanager.ui.theme.DoujinshiManagerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class CircleEditingTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var driver: AndroidSqliteDriver
    private lateinit var model: CircleDetailViewModel
    private lateinit var circles: CircleRepositoryImpl
    private val circle = Circle(CircleId("circle-edit-test"), "Original name")
    private val writeCount = AtomicInteger()

    @After
    fun tearDown() {
        if (::model.isInitialized) compose.runOnUiThread { model.viewModelScope.cancel() }
        if (::driver.isInitialized) driver.close()
    }

    @Test
    fun editButtonWaitsForInitialNameAndSavingWithoutChangesPreservesIt() {
        val readGate = CompletableDeferred<Unit>()
        show(readGate = readGate)
        compose.onNodeWithText("サークル名を一括変更").assertIsNotEnabled()
        readGate.complete(Unit)
        awaitLoaded()
        compose.onNodeWithText("サークル名を一括変更").assertIsEnabled().performClick()
        compose.onNode(hasSetTextAction()).assertTextContains(circle.name)
        compose.onNodeWithContentDescription("保存").performClick()
        compose.onNodeWithText("サークル名を一括変更").assertIsEnabled()
        assertEquals(circle, runBlocking { circles.get(circle.id) })
        assertEquals(0, writeCount.get())
    }

    @Test
    fun inputAndSaveAreDisabledUntilWriteFinishes() {
        val writeGate = CompletableDeferred<Unit>()
        show(writeGate = writeGate)
        awaitLoaded()
        compose.onNodeWithText("サークル名を一括変更").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("First name")
        compose.onNodeWithContentDescription("保存").performClick()
        compose.onNodeWithText("一括変更する").performClick()
        compose.onNodeWithText("First name").assertIsNotEnabled()
        compose.onNodeWithContentDescription("保存").assertIsNotEnabled()
        writeGate.complete(Unit)
        awaitSaved("First name")
        compose.onNodeWithText("サークル名を一括変更").assertIsEnabled().performClick()
        compose.onNode(hasSetTextAction()).assertIsEnabled().performTextReplacement("Latest name")
        compose.onNodeWithContentDescription("保存").assertIsEnabled().performClick()
        compose.onNodeWithText("一括変更する").performClick()
        awaitSaved("Latest name")
        assertEquals("Latest name", runBlocking { circles.get(circle.id).name })
        assertEquals(2, writeCount.get())
    }

    @Test
    fun failedSaveShowsErrorAndKeepsInputForRetry() {
        show(failFirstWrite = true)
        awaitLoaded()
        compose.onNodeWithText("サークル名を一括変更").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Draft")
        compose.onNodeWithContentDescription("保存").performClick()
        compose.onNodeWithText("一括変更する").performClick()
        compose.waitUntil(5_000) { model.uiState.value.saveError }
        compose.onNodeWithText("サークル名の保存に失敗しました").assertExists()
        compose.onNode(hasSetTextAction()).assertIsEnabled().assertTextContains("Draft")
        compose.onNodeWithContentDescription("保存").assertIsEnabled().performClick()
        compose.onNodeWithText("一括変更する").performClick()
        awaitSaved("Draft")
        assertEquals("Draft", runBlocking { circles.get(circle.id).name })
        assertEquals(2, writeCount.get())
    }

    @Test
    fun confirmationShowsAll31BooksAndCancelDoesNotSave() {
        show(bookCount = 31)
        awaitLoaded()
        compose.onNodeWithText("サークル名を一括変更").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Renamed")
        compose.onNodeWithContentDescription("保存").performClick()
        compose.onNodeWithText("Original name → Renamed\nこのサークルに属する全31冊に反映されます。").assertExists()
        assertEquals(circle, runBlocking { circles.get(circle.id) })
        compose.onNodeWithText("キャンセル").performClick()
        compose.onNode(hasSetTextAction()).assertIsEnabled().assertTextContains("Renamed")
        assertEquals(0, writeCount.get())
        compose.onNodeWithContentDescription("保存").performClick()
        compose.onNodeWithText("一括変更する").performClick()
        awaitSaved("Renamed")
        val books = DoujinshiRepositoryImpl(Database(driver).doujinshiQueries)
        val names = runBlocking { books.search(size = 100).list.map { it.circle?.name } }
        assertEquals(List(31) { "Renamed" }, names)
        assertEquals(1, writeCount.get())
    }

    @Test
    fun blankNameKeepsInputEnabledAndCountFailureCanBeRetried() {
        show(failFirstCount = true)
        awaitLoaded()
        compose.onNodeWithText("サークル名を一括変更").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("　\t")
        compose.onNode(hasSetTextAction()).assertIsEnabled()
        compose.onNodeWithContentDescription("保存").assertIsNotEnabled()
        compose.onNodeWithText("サークル名を入力してください").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("Draft")
        compose.onNodeWithContentDescription("保存").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { model.uiState.value.countError }
        compose.onNodeWithText("影響する冊数の確認に失敗しました。もう一度保存してください").assertExists()
        compose.onNode(hasSetTextAction()).assertTextContains("Draft")
        assertEquals(0, writeCount.get())
        compose.onNodeWithContentDescription("保存").performClick()
        compose.onNodeWithText("一括変更する").performClick()
        awaitSaved("Draft")
    }

    private fun awaitLoaded() {
        compose.waitUntil(5_000) { model.uiState.value.hasLoaded }
    }

    private fun awaitSaved(name: String) {
        compose.waitUntil(5_000) {
            val state = model.uiState.value
            !state.saving && !state.refreshing && state.bindingModel.circle.name == name
        }
        compose.onNodeWithText("サークル名を一括変更").assertIsEnabled()
    }

    private fun show(
        readGate: CompletableDeferred<Unit>? = null,
        writeGate: CompletableDeferred<Unit>? = null,
        failFirstWrite: Boolean = false,
        failFirstCount: Boolean = false,
        bookCount: Int = 0,
    ) {
        // In-memory data keeps the installed app's library untouched.
        driver = AndroidSqliteDriver(Database.Schema, InstrumentationRegistry.getInstrumentation().targetContext, name = null)
        val db = Database(driver)
        circles = CircleRepositoryImpl(db.circleQueries)
        val books = DoujinshiRepositoryImpl(db.doujinshiQueries)
        runBlocking {
            circles.save(circle)
            repeat(bookCount) { index ->
                books.save(Doujinshi(
                    DoujinshiId("book-$index"), "Book $index", circle, emptyList(), emptyList(), null, null,
                    emptyList(), Instant.fromEpochSeconds(index.toLong()),
                ))
            }
        }
        val shouldFailCount = AtomicBoolean(failFirstCount)
        val controlledBooks = object : DoujinshiRepository by books {
            override suspend fun countByCircle(circleId: CircleId): Long {
                if (shouldFailCount.compareAndSet(true, false)) error("Test count failure")
                return books.countByCircle(circleId)
            }
            override suspend fun search(searchSpec: DoujinshiSearchSpec, page: Int, size: Int): DoujinshiSearchResult {
                readGate?.await()
                return books.search(searchSpec, page, size)
            }
        }
        val shouldFail = AtomicBoolean(failFirstWrite)
        val controlledCircles = object : CircleRepository by circles {
            override suspend fun update(circle: Circle) {
                writeCount.incrementAndGet()
                writeGate?.await()
                if (shouldFail.compareAndSet(true, false)) error("Test write failure")
                circles.update(circle)
            }
        }
        compose.runOnUiThread {
            model = CircleDetailViewModel(circle.id, controlledCircles, controlledBooks)
        }
        compose.setContent {
            DoujinshiManagerTheme {
                CircleDetailPage(circle.id, rememberNavController(), model)
            }
        }
    }
}
