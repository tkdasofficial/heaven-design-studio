package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ProjectJsonCodec
import com.example.domain.model.*
import com.example.engine3d.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app metadata and offline permissions comply with PRD`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Heaven Studio", context.getString(R.string.app_name))
        val internetGranted = context.checkSelfPermission(Manifest.permission.INTERNET)
        assertNotEquals(PackageManager.PERMISSION_GRANTED, internetGranted)
    }

    @Test
    fun `all 9 procedural primitives and modifiers generate valid geometry`() {
        PrimitiveType.entries.forEach { prim ->
            val obj = SceneObject3D(
                id = "test_${prim.name}",
                name = prim.label,
                kind = ObjectKind3D.MESH,
                primitiveType = prim,
                paramA = prim.defaultParamA,
                paramB = prim.defaultParamB,
                modifiers = listOf(Modifier3D("m1", ModifierType.MIRROR, enabled = true, axis = "X"))
            )
            val mesh = PrimitiveMeshGenerator.generateForObject(obj)
            assertTrue("${prim.label} should have vertices", mesh.vertexCount > 0)
            assertTrue("${prim.label} should have wire edges", mesh.wireIndices.isNotEmpty())
        }
    }

    @Test
    fun `procedural taperFactor deforms vertices along Y cleanly`() {
        val baseCube = SceneObject3D(
            id = "cube_base",
            name = "Base Cube",
            kind = ObjectKind3D.MESH,
            primitiveType = PrimitiveType.CUBE,
            paramA = 2.0f,
            paramB = 2,
            taperFactor = 0f
        )
        val taperedCube = baseCube.copy(taperFactor = 0.75f)
        val baseMesh = PrimitiveMeshGenerator.generateForObject(baseCube)
        val taperedMesh = PrimitiveMeshGenerator.generateForObject(taperedCube)
        assertEquals(baseMesh.vertexCount, taperedMesh.vertexCount)

        // Compare top-most vertices (positive Y) vs bottom-most vertices (negative Y)
        var maxTopXBase = 0f
        var maxTopXTaper = 0f
        for (i in 0 until baseMesh.vertexCount) {
            val by = baseMesh.vertices[i * 3 + 1]
            val bx = kotlin.math.abs(baseMesh.vertices[i * 3])
            val tx = kotlin.math.abs(taperedMesh.vertices[i * 3])
            if (by > 0.5f) {
                if (bx > maxTopXBase) maxTopXBase = bx
                if (tx > maxTopXTaper) maxTopXTaper = tx
            }
        }
        assertTrue("Positive taper should narrow top vertices ($maxTopXTaper < $maxTopXBase)", maxTopXTaper < maxTopXBase)
    }

    @Test
    fun `large world double precision and floating origin rebasing preserve accuracy at 500km`() {
        val camTarget = Vec3d(500_000.0, 250.0, -420_000.0)
        val rebased = FloatingOriginManager.rebaseIfNeeded(
            current = WorldOriginState(),
            cameraTarget = camTarget,
            thresholdMeters = 512.0,
            enabled = true
        )
        assertEquals(1, rebased.rebaseCount)
        assertEquals(500_000.0, rebased.origin.x, 1e-6)

        val nearbyObject = Vec3d(500_003.25, 251.5, -419_998.75)
        val rel = (nearbyObject - rebased.origin).toVec3()
        assertEquals(3.25f, rel.x, 0.001f)
        assertEquals(1.5f, rel.y, 0.001f)
        assertEquals(1.25f, rel.z, 0.001f)
    }

    @Test
    fun `large world engine streams chunks, culls frustum and occlusion, selects LODs, and batches GPU instances`() {
        val engine = LargeWorldEngine()
        val lowCaps = DeviceCapabilities(totalRamMb = 1536, isLowRamDevice = true, glEsVersion = "2.0", recommendedQuality = ViewportQuality.LOW_BATTERY)
        val highCaps = DeviceCapabilities(totalRamMb = 8192, isLowRamDevice = false, glEsVersion = "3.2", recommendedQuality = ViewportQuality.HIGH)

        val lowCfg = AdaptiveScalabilityConfig.fromDevice(lowCaps, ViewportQuality.HIGH, null)
        val balCfg = AdaptiveScalabilityConfig.fromDevice(highCaps, ViewportQuality.BALANCED, null)
        val highCfg = AdaptiveScalabilityConfig.fromDevice(highCaps, ViewportQuality.HIGH, null)

        // Low RAM device caps HIGH to BALANCED; HIGH > BALANCED > LOW_BATTERY render distances
        assertEquals(ViewportQuality.BALANCED, lowCfg.qualityTier)
        assertTrue(highCfg.maxRenderDistanceMeters > balCfg.maxRenderDistanceMeters)
        val trueLow = AdaptiveScalabilityConfig.fromDevice(lowCaps, ViewportQuality.LOW_BATTERY, null)
        assertTrue(balCfg.maxRenderDistanceMeters > trueLow.maxRenderDistanceMeters)

        // Camera at origin looking toward -Z (yawDeg=0, pitchDeg=0 places eye at +Z looking at origin)
        val scene = Workspace3DDocument(
            camera = Camera3DState(targetX = 0.0, targetY = 0.0, targetZ = -20.0, yawDeg = 0f, pitchDeg = 0f, distance = 20.0),
            objects = listOf(
                // Foreground occluder at (0, 0, -15)
                SceneObject3D(
                    id = "fg",
                    name = "Foreground Blocker",
                    kind = ObjectKind3D.MESH,
                    primitiveType = PrimitiveType.CUBE,
                    paramA = 5f,
                    paramB = 1,
                    transform = Transform3D(locX = 0.0, locY = 0.0, locZ = -15.0)
                ),
                // Small object directly behind foreground blocker at (0, 0, -80) -> occlusion culled
                SceneObject3D(
                    id = "occluded",
                    name = "Occluded Sphere",
                    kind = ObjectKind3D.MESH,
                    primitiveType = PrimitiveType.UV_SPHERE,
                    paramA = 0.5f,
                    paramB = 16,
                    transform = Transform3D(locX = 0.0, locY = 0.0, locZ = -80.0)
                ),
                // Behind camera at (0, 0, +120) -> frustum culled
                SceneObject3D(
                    id = "behind",
                    name = "Behind Camera",
                    kind = ObjectKind3D.MESH,
                    primitiveType = PrimitiveType.CUBE,
                    paramA = 1.5f,
                    paramB = 1,
                    transform = Transform3D(locX = 0.0, locY = 0.0, locZ = 120.0)
                ),
                // Distant visible instanced mesh at (800, 0, -1800) -> LOD2/LOD3 + instanced batch
                SceneObject3D(
                    id = "instanced",
                    name = "Distant Array",
                    kind = ObjectKind3D.MESH,
                    primitiveType = PrimitiveType.ICOSPHERE,
                    paramA = 2.0f,
                    paramB = 2,
                    transform = Transform3D(locX = 800.0, locY = 0.0, locZ = -1800.0),
                    instanceCount = 16,
                    instanceSpacing = 12.0
                ),
                // Far beyond 15km horizon -> culled by chunk/distance
                SceneObject3D(
                    id = "beyond_horizon",
                    name = "Beyond Horizon",
                    kind = ObjectKind3D.MESH,
                    primitiveType = PrimitiveType.CUBE,
                    paramA = 2.0f,
                    paramB = 1,
                    transform = Transform3D(locX = 0.0, locY = 0.0, locZ = -200_000.0)
                )
            )
        )

        val plan = engine.planFrame(scene, selectedIds = emptySet(), aspect = 1.8f, adaptive = balCfg)
        assertTrue("Beyond-horizon object should be distance/chunk culled", plan.telemetry.culledByDistanceOrChunk >= 1)
        assertTrue("Behind-camera object should be frustum culled", plan.telemetry.culledByFrustum >= 1)
        assertTrue("Tiny sphere behind foreground cube should be occlusion culled", plan.telemetry.culledByOcclusion >= 1)
        assertTrue("Distant instances should downgrade LOD tier", (plan.telemetry.lod2Count + plan.telemetry.lod3ProxyCount) >= 1)
        assertTrue("Instanced objects should share batches fewer than total visible instances", plan.telemetry.instancedBatches < plan.telemetry.visibleInstances)
    }

    @Test
    fun `project json codec round trips 2D, 3D double coordinates, taperFactor, and largeWorld settings`() {
        val doc3D = ProjectDocument(
            metadata = ProjectMetadata(
                id = "p3d",
                name = "Large World 3D",
                type = ProjectType.MODELING_3D,
                createdAt = 100L,
                modifiedAt = 200L,
                lastOpenedAt = 200L
            ),
            state3D = Workspace3DDocument(
                objects = listOf(
                    SceneObject3D(
                        id = "o1",
                        name = "MegaCube",
                        kind = ObjectKind3D.MESH,
                        primitiveType = PrimitiveType.CUBE,
                        paramA = 12.5f,
                        paramB = 1,
                        transform = Transform3D(
                            locX = 250_000.75,
                            locY = 42.5,
                            locZ = -180_000.25,
                            scaleX = 1200.5,
                            scaleY = 1200.5,
                            scaleZ = 1200.5
                        ),
                        instanceCount = 64,
                        instanceSpacing = 45.0,
                        lodBias = 1.5f,
                        taperFactor = 0.45f
                    )
                ),
                largeWorld = LargeWorldSettings(
                    chunkSizeMeters = 1024.0,
                    floatingOriginEnabled = true,
                    customRenderDistanceMeters = 500_000.0
                )
            )
        )
        val encoded = ProjectJsonCodec.encode(doc3D)
        val decoded = ProjectJsonCodec.decode(encoded)
        assertEquals("Large World 3D", decoded.metadata.name)
        assertEquals(1, decoded.state3D.objects.size)
        val obj = decoded.state3D.objects.first()
        assertEquals(250_000.75, obj.transform.locX, 1e-4)
        assertEquals(-180_000.25, obj.transform.locZ, 1e-4)
        assertEquals(1200.5, obj.transform.scaleX, 1e-4)
        assertEquals(64, obj.instanceCount)
        assertEquals(45.0, obj.instanceSpacing, 1e-4)
        assertEquals(0.45f, obj.taperFactor, 1e-4f)
        assertEquals(1024.0, decoded.state3D.largeWorld.chunkSizeMeters, 1e-4)
        assertEquals(500_000.0, decoded.state3D.largeWorld.customRenderDistanceMeters ?: 0.0, 1e-4)
    }

    @Test
    fun `home screen renders offline header, actions, and opens settings`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("HEAVEN STUDIO").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_search_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_settings_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_create_project_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_import_project_button").assertIsDisplayed()

        // Navigate to Settings and verify offline-only categories
        composeTestRule.onNodeWithTag("home_settings_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_cat_appearance").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_cat_performance").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_cat_reset").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_back_button").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `3D workspace dynamic panels, 16x9 viewport layout, contextual toolbar, and modeling workflows`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_create_project_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("choice_modeling_3d").performClick()
        composeTestRule.onNodeWithTag("create_continue_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("create_submit_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            composeTestRule.onAllNodesWithTag("viewport_3d_frame").fetchSemanticsNodes().isNotEmpty()
        }

        // Scenario 1: Default state -> BOTH Left and Right panels are CLOSED; viewport is visible
        composeTestRule.onNodeWithTag("left_panel_container").assertDoesNotExist()
        composeTestRule.onNodeWithTag("right_panel_container").assertDoesNotExist()
        composeTestRule.onNodeWithTag("empty_3d_scene_hint").assertIsDisplayed()

        // Scenario 7 & 8: Verify strict 16:9 viewport bounds with both panels closed
        val closedBounds = composeTestRule.onNodeWithTag("viewport_3d_frame").fetchSemanticsNode().boundsInRoot
        assertEquals(16f / 9f, closedBounds.width / closedBounds.height, 0.03f)

        // Scenario 2: Open Left Panel via Left toggle -> Left opens, Right stays closed
        composeTestRule.onNodeWithTag("left_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_panel_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("right_panel_container").assertDoesNotExist()

        // Verify viewport resizes/shifts right and keeps 16:9 aspect ratio without overlapping Left Panel
        val leftBounds = composeTestRule.onNodeWithTag("left_panel_container").fetchSemanticsNode().boundsInRoot
        val vpWithLeft = composeTestRule.onNodeWithTag("viewport_3d_frame").fetchSemanticsNode().boundsInRoot
        assertEquals(16f / 9f, vpWithLeft.width / vpWithLeft.height, 0.03f)
        assertTrue("Viewport left edge must not overlap left panel", vpWithLeft.left >= leftBounds.right - 1f)
        assertTrue("Viewport should resize or shift when left panel opens", vpWithLeft.left > closedBounds.left)

        // Scenario 5 & 6: Navigate Left Panel -> Object Creation -> Primitive Selection -> Cube Settings -> Add Cube
        composeTestRule.onNodeWithTag("left_cat_object_creation").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_panel_back").assertIsDisplayed()
        composeTestRule.onNodeWithTag("left_sub_primitives").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("add_primitive_cube").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_add_primitive").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("empty_3d_scene_hint").assertDoesNotExist()

        // Verify Back button inside Left Panel returns cleanly toward Main Menu
        composeTestRule.onNodeWithTag("left_panel_back").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("add_primitive_cube").assertIsDisplayed()
        composeTestRule.onNodeWithTag("left_panel_back").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_sub_primitives").assertIsDisplayed()
        composeTestRule.onNodeWithTag("left_panel_back").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_cat_object_creation").assertIsDisplayed()

        // Scenario 3 & 11: Tap Right Panel toggle while Left is open -> Left auto-closes, Right opens, Cube selection stays intact
        composeTestRule.onNodeWithTag("right_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_panel_container").assertDoesNotExist()
        composeTestRule.onNodeWithTag("right_panel_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("workspace_mode_label").assertTextEquals("Object Mode")
        composeTestRule.onNodeWithTag("workspace_selection_label").assertTextEquals("Cube")

        // Scenario 7 & 8: Verify viewport preserves strict 16:9 and does not overlap Right Panel
        val rightBounds = composeTestRule.onNodeWithTag("right_panel_container").fetchSemanticsNode().boundsInRoot
        val vpWithRight = composeTestRule.onNodeWithTag("viewport_3d_frame").fetchSemanticsNode().boundsInRoot
        assertEquals(16f / 9f, vpWithRight.width / vpWithRight.height, 0.03f)
        assertTrue("Viewport right edge must not overlap right panel", vpWithRight.right <= rightBounds.left + 1f)

        // Scenario 5 & 6 inside Right Panel: Transform -> Double precision numeric entry -> Back -> Render & Viewport -> Rebase Origin
        composeTestRule.onNodeWithTag("right_cat_transform").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("loc_x_input").performTextReplacement("25000")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("loc_x_input").assertTextContains("25000")
        composeTestRule.onNodeWithTag("right_panel_back").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("right_cat_render_viewport").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("large_world_settings_section").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("rebase_origin_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Scenario 4: Tap Right Panel toggle again to close Right Panel; then toggle Left open & closed repeatedly
        composeTestRule.onNodeWithTag("right_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("right_panel_container").assertDoesNotExist()
        composeTestRule.onNodeWithTag("left_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_panel_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("left_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_panel_container").assertDoesNotExist()

        // Scenario 9 & 10: Bottom scrollable contextual horizontal toolbar + interactive Stretch & Taper strips
        composeTestRule.onNodeWithTag("bottom_context_toolbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_op_stretch").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("active_op_control_strip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("op_stretch_inc").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_op_taper").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("op_taper_slider").assertIsDisplayed()

        // Enter Edit Mode via Left Panel -> Edit Mode, and verify Edit-contextual bottom tools (Extrude) appear
        composeTestRule.onNodeWithTag("left_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("left_cat_edit_mode").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mode3d_edit").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("workspace_mode_label").assertTextEquals("Edit Mode")
        composeTestRule.onNodeWithTag("workspace_selection_label").assertTextEquals("Cube")
        composeTestRule.onNodeWithTag("left_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        // Entering Edit Mode automatically surfaces the Edit-contextual Extrude strip
        composeTestRule.onNodeWithTag("bottom_op_extrude").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("op_extrude_step").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        // Tapping active tool toggles operation strip off, and tapping again restores it
        composeTestRule.onNodeWithTag("bottom_op_extrude").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("op_extrude_step").assertDoesNotExist()
        composeTestRule.onNodeWithTag("bottom_op_extrude").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("op_extrude_step").assertIsDisplayed()

        // Scenario 12: Leaving modified project triggers Unsaved Changes Guard
        composeTestRule.onNodeWithTag("workspace_home_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Unsaved Changes").assertIsDisplayed()
        composeTestRule.onNodeWithText("Save & Leave").assertIsDisplayed()
        composeTestRule.onNodeWithText("Leave Without Saving").assertIsDisplayed()
    }

    @Test
    fun `create 2D project, insert basic shape, and toggle timeline`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_create_project_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("choice_design_2d").performClick()
        composeTestRule.onNodeWithTag("create_continue_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("create_submit_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            composeTestRule.onAllNodesWithTag("2d_left_tab_2").fetchSemanticsNodes().isNotEmpty()
        }

        // Switch to Shapes tab in 2D Left Panel and insert Rectangle
        composeTestRule.onNodeWithTag("2d_left_tab_2").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("insert_shape_rectangle").performClick()
        composeTestRule.waitForIdle()

        // Floating contextual toolbar should appear for selected shape
        composeTestRule.onNodeWithTag("floating_contextual_toolbar").assertIsDisplayed()

        // Toggle 2D timeline open from bottom bar
        composeTestRule.onNodeWithTag("workspace_toggle_timeline_bar").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("timeline2d_add_frame").assertIsDisplayed()
    }

    @Test
    fun `import dialog and help dialog open and remain honest offline`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_import_project_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Import Project / File").assertIsDisplayed()
        composeTestRule.onNodeWithText("Browse Local Files").assertIsDisplayed()
        composeTestRule.onNodeWithTag("import_close_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("home_help_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Offline Help & Shortcuts").assertIsDisplayed()
        composeTestRule.onNodeWithTag("help_close_button").performClick()
        composeTestRule.waitForIdle()
    }
}
