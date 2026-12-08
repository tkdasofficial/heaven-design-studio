package com.heaven.studio.android

import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.engine3d.EditableMesh
import com.heaven.studio.android.engine3d.materials.MaterialPresetsAndWorkflows
import com.heaven.studio.android.engine3d.textures.TextureAssetManager
import org.junit.Assert.*
import org.junit.Test

class Phase5MaterialAndPbrTest {

    @Test
    fun `builtInPresets contains 22 physically distinct editable presets covering all requested materials`() {
        val presets = MaterialPresetsAndWorkflows.builtInPresets
        assertEquals(22, presets.size)

        val names = presets.map { it.name.lowercase() }
        listOf("metal", "chrome", "gold", "silver", "copper", "steel", "aluminum",
            "plastic", "rubber", "leather", "wood", "concrete", "stone", "glass",
            "ceramic", "fabric", "skin", "water", "emissive").forEach { req ->
            assertTrue("Expected preset matching '$req'", names.any { it.contains(req) })
        }

        val gold = MaterialPresetsAndWorkflows.createMaterialFromPreset(presets.first { it.id == "preset_gold" })
        assertEquals(1.0f, gold.metallic, 1e-4f)
        assertTrue(gold.roughness < 0.25f)

        val glass = MaterialPresetsAndWorkflows.createMaterialFromPreset(presets.first { it.id == "preset_glass" })
        assertTrue(glass.transmission > 0.8f)
        assertEquals(MaterialAlphaMode.BLEND, glass.alphaMode)
        assertEquals(1.52f, glass.ior, 1e-3f)
    }

    @Test
    fun `metallic roughness and specular glossiness workflow conversion preserves physical roughness and albedo`() {
        val plastic = MaterialPresetsAndWorkflows.createMaterialFromPreset(
            MaterialPresetsAndWorkflows.builtInPresets.first { it.id == "preset_plastic" }
        ).copy(baseColorArgb = 0xFF38BDF8, metallic = 0.0f, roughness = 0.28f)

        val specGloss = MaterialPresetsAndWorkflows.convertMetallicRoughnessToSpecularGlossiness(plastic)
        assertEquals(PbrWorkflowMode.SPECULAR_GLOSSINESS, specGloss.workflow)
        assertEquals(0.72f, specGloss.glossiness, 0.01f)

        val roundTrip = MaterialPresetsAndWorkflows.convertSpecularGlossinessToMetallicRoughness(specGloss)
        assertEquals(PbrWorkflowMode.METALLIC_ROUGHNESS, roundTrip.workflow)
        assertEquals(0.28f, roundTrip.roughness, 0.02f)
        assertTrue(roundTrip.metallic < 0.12f)
    }

    @Test
    fun `autoBuildMaterialFromAvailableTextures matches albedo normal roughness metallic ao emissive by name or hint`() {
        val texAlb = TextureAssetManager.createBlankTexture("HeroArmor_Albedo", 64, 64, 0xFFCC4444.toInt(), TextureMapChannel.BASE_COLOR)
        val texNorm = TextureAssetManager.createBlankTexture("HeroArmor_Normal", 64, 64, 0xFF8080FF.toInt(), TextureMapChannel.NORMAL)
        val texRough = TextureAssetManager.createBlankTexture("HeroArmor_Roughness", 64, 64, 0xFF555555.toInt(), TextureMapChannel.ROUGHNESS)
        val texMetal = TextureAssetManager.createBlankTexture("HeroArmor_Metallic", 64, 64, 0xFFDDDDDD.toInt(), TextureMapChannel.METALLIC)
        val texAo = TextureAssetManager.createBlankTexture("HeroArmor_AO", 64, 64, 0xFFFFFFFF.toInt(), TextureMapChannel.AMBIENT_OCCLUSION)

        val preset = MaterialPresetsAndWorkflows.builtInPresets.first { it.id == "preset_steel" }
        val built = MaterialPresetsAndWorkflows.autoBuildMaterialFromAvailableTextures(
            basePreset = preset,
            availableTextures = listOf(texAlb, texNorm, texRough, texMetal, texAo)
        )
        assertEquals(texAlb.id, built.textureIdFor(TextureMapChannel.BASE_COLOR))
        assertEquals(texNorm.id, built.textureIdFor(TextureMapChannel.NORMAL))
        assertEquals(texRough.id, built.textureIdFor(TextureMapChannel.ROUGHNESS))
        assertEquals(texMetal.id, built.textureIdFor(TextureMapChannel.METALLIC))
        assertEquals(texAo.id, built.textureIdFor(TextureMapChannel.AMBIENT_OCCLUSION))
    }

    @Test
    fun `multi-material per-face assignment and material layer stack bake work accurately`() {
        val cube = SceneObject3D("cube_1", "Cube", ObjectKind3D.MESH, primitiveType = PrimitiveType.CUBE)
        val faceCount = EditableMesh.fromSceneObject(cube).faces.size
        var obj = MaterialPresetsAndWorkflows.assignPrimaryMaterialToObject(cube, "mat_a")
        obj = MaterialPresetsAndWorkflows.assignMaterialToFaces(obj, "mat_b", setOf(0, 1), faceCount)

        assertEquals(listOf("mat_a", "mat_b"), obj.allAssignedMaterialIds())
        assertEquals("mat_b", obj.materialIdForFace(0))
        assertEquals("mat_b", obj.materialIdForFace(1))
        assertEquals("mat_a", obj.materialIdForFace(2))

        val layeredMat = MaterialSlot3D(
            id = "mat_layered",
            name = "Weathered Steel",
            baseColorArgb = 0xFF64748B,
            metallic = 0.85f,
            roughness = 0.3f,
            materialLayers = listOf(
                MaterialLayerSpec(name = "EdgeWear", blendMode = MaterialLayerBlendMode.EDGE_WEAR, opacity = 0.8f, baseColorArgb = 0xFFF1F5F9, roughness = 0.15f),
                MaterialLayerSpec(name = "DirtCavity", blendMode = MaterialLayerBlendMode.DIRT_CAVITY, opacity = 0.5f, baseColorArgb = 0xFF3F2E21, roughness = 0.9f)
            )
        )
        val baked = MaterialPresetsAndWorkflows.bakeMaterialLayersToTextures(layeredMat, emptyMap(), 64, 64)
        assertNotNull(baked)
        val (alb, rgh, met) = baked!!
        assertEquals(64, alb.width)
        assertEquals(TextureMapChannel.BASE_COLOR, alb.channelHint)
        assertEquals(TextureMapChannel.ROUGHNESS, rgh.channelHint)
        assertEquals(TextureMapChannel.METALLIC, met.channelHint)

        val orm = MaterialPresetsAndWorkflows.packOrmTexture("ORM_Pack", aoTex = null, roughTex = rgh, metalTex = met, targetWidth = 64, targetHeight = 64)
        assertEquals(64 * 64, orm.flattenedArgb.size)
        val samplePx = orm.flattenedArgb[0]
        val rChannel = (samplePx ushr 16) and 0xFF
        assertTrue("AO channel in R should be 255", rChannel >= 250)
    }
}
