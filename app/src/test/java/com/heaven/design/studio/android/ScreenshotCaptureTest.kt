package com.heaven.design.studio.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w840dp-h412dp-land-xhdpi")
class ScreenshotCaptureTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    private fun saveCurrentScreenBitmap(fileName: String): File {
        composeTestRule.waitForIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val bitmap: Bitmap = runCatching {
            composeTestRule.onRoot().captureToImage().asAndroidBitmap()
        }.getOrElse {
            val decor = composeTestRule.activity.window.decorView
            val w = decor.width.coerceAtLeast(1680)
            val h = decor.height.coerceAtLeast(824)
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                decor.draw(Canvas(bmp))
            }
        }

        val userDir = File(System.getProperty("user.dir") ?: ".")
        val rootDir = if (userDir.name == "app" && userDir.parentFile != null) userDir.parentFile else userDir
        val outDir = File(rootDir, "outputs/screenshots").apply { mkdirs() }
        val outFile = File(outDir, fileName)
        outFile.outputStream().use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        val artifactDir = File("/.aistudio/artifacts/brain/800e895a-4ae4-46bf-86dc-f0c4b0e96379")
        if (artifactDir.exists()) {
            File(artifactDir, fileName).outputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        }
        assertTrue("Screenshot $fileName should be non-empty", outFile.length() > 1024L)
        return outFile
    }

    @Test
    fun `capture mobile landscape screenshots for Home, 3D Workspace, and 2D Workspace`() {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("home_create_project_button").fetchSemanticsNodes().isNotEmpty()
        }

        // 1. Create a 3D Project, add a sphere/cube object so viewport renders rich 3D scene, then capture 3D Workspace
        composeTestRule.onNodeWithTag("home_create_project_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("choice_modeling_3d").performClick()
        composeTestRule.onNodeWithTag("create_continue_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("create_name_input").performTextReplacement("Concept Torus 3D")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("create_submit_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("viewport_3d_frame").fetchSemanticsNodes().isNotEmpty()
        }

        // Add a Torus primitive so 3D viewport displays geometry
        composeTestRule.onNodeWithTag("left_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_cat_object_creation").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_sub_primitives").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("add_primitive_torus").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_add_primitive").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_panel_edge_close").performClick()
        composeTestRule.waitForIdle()

        saveCurrentScreenBitmap("workspace_3d_landscape.png")

        // Leave back to Home (save & leave so project appears on Home)
        composeTestRule.onNodeWithTag("workspace_home_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("unsaved_save_and_leave_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("home_create_project_button").fetchSemanticsNodes().isNotEmpty()
        }

        // 2. Create a 2D Project, insert shapes so 2D canvas displays content, then capture 2D Workspace
        composeTestRule.onNodeWithTag("home_create_project_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("choice_design_2d").performClick()
        composeTestRule.onNodeWithTag("create_continue_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("create_name_input").performTextReplacement("Poster Layout 2D")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("create_submit_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("2d_left_tab_2").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithTag("2d_left_tab_2").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("insert_shape_rectangle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("insert_shape_star").performClick()
        composeTestRule.waitForIdle()

        saveCurrentScreenBitmap("workspace_2d_landscape.png")

        // Save & return to Home and capture Home screen populated with both projects!
        composeTestRule.onNodeWithTag("workspace_home_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("unsaved_save_and_leave_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("home_create_project_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        saveCurrentScreenBitmap("home_landscape.png")
    }
}
