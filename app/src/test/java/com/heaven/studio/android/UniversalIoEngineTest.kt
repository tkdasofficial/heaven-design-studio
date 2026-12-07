package com.heaven.studio.android

import com.heaven.studio.android.data.local.ProjectJsonCodec
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.io.*
import com.heaven.studio.android.io.codecs2d.RasterHdrPsdCodec
import com.heaven.studio.android.io.codecs2d.SvgAiGifCodec
import com.heaven.studio.android.io.codecs2d.Universal2DEngine
import com.heaven.studio.android.io.codecs3d.Universal3DEngine
import com.heaven.studio.android.io.media.MediaAndArchiveEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UniversalIoEngineTest {

    private fun sampleScene3D(): UniversalScene3D {
        val positions = floatArrayOf(
            0f, 0f, 0f,
            1f, 0f, 0f,
            0f, 1f, 0f
        )
        val normals = floatArrayOf(
            0f, 0f, 1f,
            0f, 0f, 1f,
            0f, 0f, 1f
        )
        val uvs = floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f
        )
        val colors = floatArrayOf(
            1f, 0f, 0f,
            0f, 1f, 0f,
            0f, 0f, 1f
        )
        val mesh = UniversalMesh(
            id = "m0",
            name = "SampleTri",
            positions = positions,
            normals = normals,
            uvs = uvs,
            colors = colors,
            indices = intArrayOf(0, 1, 2),
            materialIndex = 0
        )
        val mat = UniversalMaterial(
            id = "mat0",
            name = "HeroMat",
            baseColorRgba = floatArrayOf(0.8f, 0.3f, 0.2f, 1f),
            metallic = 0.25f,
            roughness = 0.4f
        )
        val node = UniversalNode3D(
            id = "node0",
            name = "SampleNode",
            meshIndices = listOf(0),
            translation = doubleArrayOf(1.0, 2.0, 3.0)
        )
        val anim = UniversalAnimationClip(
            id = "clip0",
            name = "Bounce",
            durationSec = 1.0f,
            tracks = listOf(
                UniversalKeyframeTrack(
                    targetNodeId = "node0",
                    property = "translation",
                    timesSec = floatArrayOf(0f, 1f),
                    values = floatArrayOf(1f, 2f, 3f, 2f, 4f, 3f),
                    componentsPerSample = 3
                )
            )
        )
        return UniversalScene3D(
            sourceFormat = FileFormatId.HSTUDIO,
            name = "TestScene",
            meshes = listOf(mesh),
            materials = listOf(mat),
            nodes = listOf(node),
            animations = listOf(anim)
        )
    }

    private fun sampleRaster2x2(): UniversalRasterImage {
        val pixels = intArrayOf(
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(),
            0xFF0000FF.toInt(), 0x80FFFFFF.toInt()
        )
        return UniversalRasterImage(2, 2, pixels, hasAlpha = true, dpiX = 144, dpiY = 144)
    }

    @Test
    fun `file detection identifies magic signatures even with mismatched extension`() {
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13)
        val detectedPng = FileDetectionEngine.detect("mystery.dat", pngHeader)
        assertEquals(FileFormatId.PNG, detectedPng.format)
        assertEquals(IoAssetCategory.IMAGE_2D, detectedPng.category)

        val psdMagic = "8BPS\u0000\u0001".toByteArray(Charsets.US_ASCII) + ByteArray(20)
        assertEquals(FileFormatId.PSD, FileDetectionEngine.detect("art.bin", psdMagic).format)

        val exrMagic = byteArrayOf(0x76, 0x2F, 0x31, 0x01, 2, 0, 0, 0)
        assertEquals(FileFormatId.EXR, FileDetectionEngine.detect("shot.exr", exrMagic).format)

        val hdrMagic = "#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y 1 +X 1\n".toByteArray(Charsets.US_ASCII)
        assertEquals(FileFormatId.HDR, FileDetectionEngine.detect("env.hdr", hdrMagic).format)
    }

    @Test
    fun `universal 3D codecs round trip all full read-write formats`() {
        val scene = sampleScene3D()
        val formats = listOf(
            FileFormatId.OBJ,
            FileFormatId.STL,
            FileFormatId.PLY,
            FileFormatId.GLB,
            FileFormatId.GLTF,
            FileFormatId.VRM,
            FileFormatId.DAE,
            FileFormatId.X3D,
            FileFormatId.AMF,
            FileFormatId.FMT_3MF,
            FileFormatId.FMT_3DS,
            FileFormatId.FBX,
            FileFormatId.USDA,
            FileFormatId.USDZ
        )

        for (fmt in formats) {
            val out = Universal3DEngine.exportScene3D(scene, fmt, "roundtrip_model", ExportOptions3D())
            assertTrue("${fmt.label} export bytes non-empty", out.primaryBytes.isNotEmpty())

            val opts = ImportOptions(siblingFiles = out.companionFiles, autoCenterAndScale3D = false)
            val decoded = UniversalFileEngine.inspectAndDecode(
                fileName = out.primaryFileName,
                bytes = out.primaryBytes,
                options = opts
            )
            assertTrue("${fmt.label} should validate cleanly (${decoded.validation.errors})", decoded.validation.isValid)
            val importedPayload = decoded.payload as? UniversalImportPayload.Scene3D
            assertNotNull("${fmt.label} should decode into Scene3D", importedPayload)
            val reScene = importedPayload!!.scene
            assertTrue("${fmt.label} mesh count >= 1", reScene.meshes.isNotEmpty())
            assertTrue("${fmt.label} triangle count >= 1", reScene.totalTriangles >= 1)

            if (fmt == FileFormatId.OBJ) {
                assertTrue("OBJ with materials should emit companion .mtl", out.companionFiles.keys.any { it.endsWith(".mtl") })
                assertTrue("OBJ should preserve UVs", reScene.meshes.first().uvs != null)
            }
            if (fmt == FileFormatId.GLB || fmt == FileFormatId.GLTF || fmt == FileFormatId.FBX || fmt == FileFormatId.DAE) {
                assertTrue("${fmt.label} preserves animation clip or hierarchy", reScene.nodes.isNotEmpty())
            }
        }
    }

    @Test
    fun `universal 3D partial inspectors handle USDC STEP IGES and BLEND safely`() {
        val stepData = """
            ISO-10303-21;
            HEADER;
            FILE_NAME('bracket.step','2026-01-01',('Author'),('Org'),'','','');
            ENDSEC;
            DATA;
            #1=CARTESIAN_POINT('p1',(0.0,0.0,0.0));
            #2=CARTESIAN_POINT('p2',(10.0,0.0,0.0));
            #3=CARTESIAN_POINT('p3',(0.0,10.0,0.0));
            ENDSEC;
            END-ISO-10303-21;
        """.trimIndent().toByteArray(Charsets.US_ASCII)

        val stepRes = UniversalFileEngine.inspectAndDecode("bracket.step", stepData)
        assertTrue(stepRes.validation.isValid)
        val stepScene = (stepRes.payload as UniversalImportPayload.Scene3D).scene
        assertTrue(stepScene.isPartialRepresentation)
        assertEquals("3", stepScene.metadata["cartesianPoints"])
        assertEquals(8, stepScene.totalVertices)

        val blendHeader = "BLENDER-v306".toByteArray(Charsets.US_ASCII) + ByteArray(32)
        val blendRes = UniversalFileEngine.inspectAndDecode("hero.blend", blendHeader)
        assertTrue(blendRes.validation.isValid)
        val blendScene = (blendRes.payload as UniversalImportPayload.Scene3D).scene
        assertTrue(blendScene.isPartialRepresentation)
        assertEquals("306", blendScene.metadata["blenderVersion"])

        val usdcHeader = "PXR-USDC".toByteArray(Charsets.US_ASCII) + byteArrayOf(0, 8, 0, 0) + ByteArray(28)
        val usdcRes = UniversalFileEngine.inspectAndDecode("stage.usdc", usdcHeader)
        assertTrue(usdcRes.validation.isValid)
        val usdcScene = (usdcRes.payload as UniversalImportPayload.Scene3D).scene
        assertTrue(usdcScene.isPartialRepresentation)
        assertEquals("0.8.0", usdcScene.metadata["crateVersion"])

        val igesLine = "                                                                        D      1\n"
        val igesRes = UniversalFileEngine.inspectAndDecode("part.igs", igesLine.toByteArray(Charsets.US_ASCII))
        assertTrue(igesRes.validation.isValid)
        val igesScene = (igesRes.payload as UniversalImportPayload.Scene3D).scene
        assertTrue(igesScene.isPartialRepresentation)
        assertEquals("1", igesScene.metadata["directoryLines"])
    }

    @Test
    fun `universal 2D codecs round trip BMP ICO TIFF HDR EXR PSD SVG and animated GIF`() {
        val img = sampleRaster2x2()

        // BMP
        val bmpBytes = RasterHdrPsdCodec.encodeBmp(img)
        val bmpDecoded = RasterHdrPsdCodec.decodeBmp(bmpBytes)
        assertEquals(2, bmpDecoded.width)
        assertEquals(2, bmpDecoded.height)

        // TIFF
        val tiffBytes = RasterHdrPsdCodec.encodeTiff(img)
        val tiffDecoded = RasterHdrPsdCodec.decodeTiff(tiffBytes)
        assertEquals(2, tiffDecoded.width)
        assertEquals(2, tiffDecoded.height)

        // HDR RGBE
        val hdrBytes = RasterHdrPsdCodec.encodeHdr(img)
        val hdrDecoded = RasterHdrPsdCodec.decodeHdr(hdrBytes)
        assertEquals(2, hdrDecoded.width)
        assertEquals(2, hdrDecoded.height)

        // EXR
        val exrBytes = RasterHdrPsdCodec.encodeExr(img)
        val exrDecoded = RasterHdrPsdCodec.decodeExr(exrBytes)
        assertEquals(2, exrDecoded.width)
        assertEquals(2, exrDecoded.height)

        // ICO (DIB / BMP payload fallback)
        val icoBytes = RasterHdrPsdCodec.encodeIco(img, pngBytes = null)
        val icoDecoded = RasterHdrPsdCodec.decodeIco(icoBytes)
        assertEquals(2, icoDecoded.width)
        assertEquals(2, icoDecoded.height)

        // PSD layered round-trip
        val psdDoc = UniversalDocument2D(
            sourceFormat = FileFormatId.PSD,
            name = "LayeredArt",
            width = 2,
            height = 2,
            frames = listOf(
                UniversalFrame2D(
                    "f1", "Frame 1",
                    layers = listOf(
                        UniversalLayer2D("l1", "Background", true, 1f, raster = img),
                        UniversalLayer2D("l2", "Highlights", false, 0.5f, raster = img)
                    )
                )
            )
        )
        val psdBytes = RasterHdrPsdCodec.encodePsd(psdDoc)
        val psdDecoded = RasterHdrPsdCodec.decodePsd(psdBytes, "layered.psd")
        assertEquals(2, psdDecoded.frames.first().layers.size)
        assertEquals("Background", psdDecoded.frames.first().layers[0].name)
        assertEquals("Highlights", psdDecoded.frames.first().layers[1].name)

        // Animated GIF 2-frame round-trip -> maps to ANIMATION_2D
        val gifBytes = SvgAiGifCodec.encodeAnimatedGif(listOf(img to 120, img to 250))
        val gifDoc = SvgAiGifCodec.decodeGif(gifBytes, "loop.gif")
        assertEquals(2, gifDoc.frames.size)
        val gifProject = Universal2DEngine.toProjectDocument(gifDoc, "LoopGif") { k, _ -> "$k.png" }
        assertEquals(ProjectType.ANIMATION_2D, gifProject.metadata.type)
        assertEquals(2, gifProject.state2D.frames.size)

        // SVG vector preservation without forced rasterization
        val svgText = """
            <svg xmlns="http://www.w3.org/2000/svg" width="800" height="600">
              <rect x="10" y="20" width="150" height="80" fill="#38BDF8" stroke="#FFFFFF" stroke-width="2"/>
              <circle cx="300" cy="200" r="50" fill="#F43F5E"/>
              <path d="M 10 10 L 90 10 L 50 80 Z" fill="#22C55E"/>
              <text x="40" y="120" font-size="24" fill="#FFFFFF">HEAVEN STUDIO</text>
            </svg>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val svgRes = UniversalFileEngine.inspectAndDecode("logo.svg", svgText)
        assertTrue(svgRes.validation.isValid)
        val svgDoc2D = (svgRes.payload as UniversalImportPayload.Doc2D).document
        val svgProject = Universal2DEngine.toProjectDocument(svgDoc2D, "LogoVec") { k, _ -> "$k.png" }
        val layer1 = svgProject.state2D.frames.first().layers.first()
        assertTrue("SVG should produce vector shapes without rasterizing", layer1.shapes.size >= 2)
        assertTrue("SVG should preserve vector paths", layer1.paths.isNotEmpty())
        assertTrue("SVG should preserve text elements", layer1.texts.any { it.text.contains("HEAVEN STUDIO") })
        assertTrue("SVG layer should contain zero forced raster images", layer1.images.isEmpty())

        val reExportSvg = Universal2DEngine.export2D(svgProject, FileFormatId.SVG, "logo_out")
        val svgOutStr = String(reExportSvg.primaryBytes, Charsets.UTF_8)
        assertTrue(svgOutStr.contains("<svg"))
        assertTrue(svgOutStr.contains("HEAVEN STUDIO"))
    }

    @Test
    fun `media archive inspection blocks zip slip and resolves companion obj mtl dependencies`() {
        val maliciousBaos = ByteArrayOutputStream()
        ZipOutputStream(maliciousBaos).use { zos ->
            zos.putNextEntry(ZipEntry("../../etc/passwd"))
            zos.write("root:x:0:0".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("models/cube.obj"))
            zos.write("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".toByteArray())
            zos.closeEntry()
        }

        val maliciousRes = UniversalFileEngine.inspectAndDecode("evil_pack.zip", maliciousBaos.toByteArray())
        assertFalse("Zip containing traversal path must be rejected", maliciousRes.validation.isValid)
        assertNull("Rejected zip must not yield unpacked payload", maliciousRes.payload)
        assertTrue(maliciousRes.validation.errors.any { it.contains("traversal", ignoreCase = true) })

        val cleanBaos = ByteArrayOutputStream()
        ZipOutputStream(cleanBaos).use { zos ->
            zos.putNextEntry(ZipEntry("models/cube.mtl"))
            zos.write("newmtl Clay\nKd 0.8 0.2 0.2\n".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("models/cube.obj"))
            zos.write("mtllib cube.mtl\nusemtl Clay\nv 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".toByteArray())
            zos.closeEntry()
        }

        val cleanRes = UniversalFileEngine.inspectAndDecode("asset_pack.zip", cleanBaos.toByteArray())
        assertTrue(cleanRes.validation.isValid)
        val archivePayload = cleanRes.payload as UniversalImportPayload.Archive
        val nestedObj = archivePayload.nestedAssets.firstOrNull { it.detected.format == FileFormatId.OBJ }
        assertNotNull("OBJ inside clean ZIP should be decoded with companion MTL", nestedObj)
        assertTrue(nestedObj!!.validation.missingDependencies.isEmpty())
    }

    @Test
    fun `wav and mp4 and text files are categorized properly rather than forced into 3D`() {
        // Minimal 44-byte WAV header + 4 sample bytes (16-bit mono 44100Hz)
        val wavBuf = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
        wavBuf.put("RIFF".toByteArray(Charsets.US_ASCII))
        wavBuf.putInt(40)
        wavBuf.put("WAVE".toByteArray(Charsets.US_ASCII))
        wavBuf.put("fmt ".toByteArray(Charsets.US_ASCII))
        wavBuf.putInt(16)
        wavBuf.putShort(1) // PCM
        wavBuf.putShort(1) // mono
        wavBuf.putInt(44100)
        wavBuf.putInt(88200)
        wavBuf.putShort(2)
        wavBuf.putShort(16)
        wavBuf.put("data".toByteArray(Charsets.US_ASCII))
        wavBuf.putInt(4)
        wavBuf.putInt(0)

        val wavRes = UniversalFileEngine.inspectAndDecode("click.wav", wavBuf.array())
        assertTrue(wavRes.validation.isValid)
        assertEquals(IoAssetCategory.AUDIO, wavRes.detected.category)
        val wavMedia = (wavRes.payload as UniversalImportPayload.Media).info
        assertEquals(44100, wavMedia.sampleRateHz)

        val jsonRes = UniversalFileEngine.inspectAndDecode("config.json", """{"hello":"world","count":3}""".toByteArray())
        assertTrue(jsonRes.validation.isValid)
        assertEquals(IoAssetCategory.DATA_TEXT, jsonRes.detected.category)

        val projectDoc = ProjectDocument(
            metadata = ProjectMetadata("p1", "RoundTripProj", ProjectType.MODELING_3D, 1L, 1L, 1L),
            state3D = Workspace3DDocument(objects = listOf(SceneObject3D("o1", "Cube", ObjectKind3D.MESH, PrimitiveType.CUBE)))
        )
        val rawHstudioJson = """{"format":"heaven_studio_project","schemaVersion":1,"metadata":{"id":"p1","name":"RoundTripProj"}}"""
        val hstudioRes = UniversalFileEngine.inspectAndDecode(
            fileName = "demo.hstudio",
            bytes = rawHstudioJson.toByteArray(),
            projectDecoder = { _ -> projectDoc }
        )
        assertTrue(hstudioRes.validation.isValid)
        assertEquals(IoAssetCategory.PROJECT, hstudioRes.detected.category)
    }

    @Test
    fun `job manager handles async progress and cancellation cleanly`() = runBlocking {
        val manager = ImportExportJobManager(this)
        val id = manager.submitJob("LongExport", isExport = true, format = FileFormatId.GLB) { report ->
            report(0.3f, "Working...")
            delay(5000)
        }
        delay(50)
        manager.cancelJob(id)
        delay(50)
        val job = manager.jobs.value.first { it.jobId == id }
        assertEquals(IoJobState.CANCELLED, job.state)
    }
}
