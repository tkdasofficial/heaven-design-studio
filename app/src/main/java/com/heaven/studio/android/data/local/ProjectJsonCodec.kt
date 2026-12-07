package com.heaven.studio.android.data.local

import android.util.Base64
import com.heaven.studio.android.domain.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ProjectJsonCodec {

    private const val SCHEMA_VERSION = 1

    fun encode(doc: ProjectDocument): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("format", "heaven_studio_project")

        val meta = JSONObject().apply {
            put("id", doc.metadata.id)
            put("name", doc.metadata.name)
            put("type", doc.metadata.type.name)
            put("createdAt", doc.metadata.createdAt)
            put("modifiedAt", doc.metadata.modifiedAt)
            put("lastOpenedAt", doc.metadata.lastOpenedAt)
            put("isArchived", doc.metadata.isArchived)
            put("summaryDims", doc.metadata.summaryDims)
            put("itemCount", doc.metadata.itemCount)
        }
        root.put("metadata", meta)

        val c2d = JSONObject().apply {
            put("widthPx", doc.canvas2D.widthPx)
            put("heightPx", doc.canvas2D.heightPx)
            put("orientation", doc.canvas2D.orientation.name)
            put("dpi", doc.canvas2D.dpi)
            put("backgroundMode", doc.canvas2D.backgroundMode.name)
            put("backgroundColorHex", doc.canvas2D.backgroundColorHex)
            put("colorMode", doc.canvas2D.colorMode)
        }
        root.put("canvas2D", c2d)
        root.put("state2D", encode2DState(doc.state2D))

        val c3d = JSONObject().apply {
            put("units", doc.config3D.units.name)
            put("showGrid", doc.config3D.showGrid)
            put("showAxes", doc.config3D.showAxes)
            put("gridSpacing", doc.config3D.gridSpacing.toDouble())
            put("startupViewportMode", doc.config3D.startupViewportMode.name)
            put("starterPrimitive", doc.config3D.starterPrimitive?.name ?: JSONObject.NULL)
        }
        root.put("config3D", c3d)
        root.put("state3D", encode3DState(doc.state3D))

        return root.toString()
    }

    fun decode(jsonString: String): ProjectDocument {
        val root = JSONObject(jsonString)
        val metaObj = root.getJSONObject("metadata")
        val type = ProjectType.valueOf(metaObj.optString("type", ProjectType.DESIGN_2D.name))
        val metadata = ProjectMetadata(
            id = metaObj.getString("id"),
            name = metaObj.getString("name"),
            type = type,
            createdAt = metaObj.optLong("createdAt", System.currentTimeMillis()),
            modifiedAt = metaObj.optLong("modifiedAt", System.currentTimeMillis()),
            lastOpenedAt = metaObj.optLong("lastOpenedAt", System.currentTimeMillis()),
            isArchived = metaObj.optBoolean("isArchived", false),
            estimatedBytes = jsonString.length.toLong(),
            summaryDims = metaObj.optString("summaryDims", ""),
            itemCount = metaObj.optInt("itemCount", 0)
        )

        val c2dObj = root.optJSONObject("canvas2D")
        val canvas2D = if (c2dObj != null) {
            Canvas2DConfig(
                widthPx = c2dObj.optInt("widthPx", 1920),
                heightPx = c2dObj.optInt("heightPx", 1080),
                orientation = enumOrDefault(c2dObj.optString("orientation"), CanvasOrientation.LANDSCAPE),
                dpi = c2dObj.optInt("dpi", 300),
                backgroundMode = enumOrDefault(c2dObj.optString("backgroundMode"), CanvasBackgroundMode.TRANSPARENT_CHECKER),
                backgroundColorHex = c2dObj.optLong("backgroundColorHex", 0xFFFFFFFF),
                colorMode = c2dObj.optString("colorMode", "RGB (8-bit)")
            )
        } else Canvas2DConfig()

        val state2D = root.optJSONObject("state2D")?.let { decode2DState(it) } ?: Workspace2DDocument()

        val c3dObj = root.optJSONObject("config3D")
        val config3D = if (c3dObj != null) {
            val primStr = c3dObj.optString("starterPrimitive", "")
            Scene3DConfig(
                units = enumOrDefault(c3dObj.optString("units"), SceneUnits.METRIC),
                showGrid = c3dObj.optBoolean("showGrid", true),
                showAxes = c3dObj.optBoolean("showAxes", true),
                gridSpacing = c3dObj.optDouble("gridSpacing", 1.0).toFloat(),
                startupViewportMode = enumOrDefault(c3dObj.optString("startupViewportMode"), ProjectionMode.PERSPECTIVE),
                starterPrimitive = if (primStr.isNotEmpty() && primStr != "null") runCatching { PrimitiveType.valueOf(primStr) }.getOrNull() else null
            )
        } else Scene3DConfig()

        val state3D = root.optJSONObject("state3D")?.let { decode3DState(it) } ?: Workspace3DDocument()

        return ProjectDocument(
            metadata = metadata,
            canvas2D = canvas2D,
            state2D = state2D,
            config3D = config3D,
            state3D = state3D
        )
    }

    private fun encode2DState(s: Workspace2DDocument): JSONObject = JSONObject().apply {
        put("currentFrameIndex", s.currentFrameIndex)
        put("activeLayerId", s.activeLayerId)
        put("showGrid", s.showGrid)
        put("showRulers", s.showRulers)
        put("showGuides", s.showGuides)
        put("snapToGrid", s.snapToGrid)
        put("onionSkinPrev", s.onionSkinPrev)
        put("onionSkinNext", s.onionSkinNext)
        put("onionSkinOpacity", s.onionSkinOpacity.toDouble())
        put("playbackFps", s.playbackFps)
        put("loopPlayback", s.loopPlayback)
        put("frames", JSONArray().apply {
            s.frames.forEach { frame ->
                put(JSONObject().apply {
                    put("id", frame.id)
                    put("name", frame.name)
                    put("durationMs", frame.durationMs)
                    put("layers", JSONArray().apply {
                        frame.layers.forEach { layer ->
                            put(JSONObject().apply {
                                put("id", layer.id)
                                put("name", layer.name)
                                put("isVisible", layer.isVisible)
                                put("isLocked", layer.isLocked)
                                put("opacity", layer.opacity.toDouble())
                                put("blendMode", layer.blendMode.name)
                                put("isGroup", layer.isGroup)
                                put("isClippingMask", layer.isClippingMask)
                                put("strokes", JSONArray().apply {
                                    layer.strokes.forEach { st ->
                                        put(JSONObject().apply {
                                            put("id", st.id)
                                            put("colorArgb", st.colorArgb)
                                            put("width", st.width.toDouble())
                                            put("opacity", st.opacity.toDouble())
                                            put("hardness", st.hardness.toDouble())
                                            put("isEraser", st.isEraser)
                                            put("points", JSONArray().apply {
                                                st.points.forEach { p ->
                                                    put(JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble()))
                                                }
                                            })
                                        })
                                    }
                                })
                                put("shapes", JSONArray().apply {
                                    layer.shapes.forEach { sh ->
                                        put(JSONObject().apply {
                                            put("id", sh.id)
                                            put("kind", sh.kind.name)
                                            put("x", sh.x.toDouble())
                                            put("y", sh.y.toDouble())
                                            put("width", sh.width.toDouble())
                                            put("height", sh.height.toDouble())
                                            put("rotationDeg", sh.rotationDeg.toDouble())
                                            put("fillArgb", sh.fillArgb)
                                            put("strokeArgb", sh.strokeArgb)
                                            put("strokeWidth", sh.strokeWidth.toDouble())
                                            put("cornerRadius", sh.cornerRadius.toDouble())
                                            put("sides", sh.sides)
                                            put("opacity", sh.opacity.toDouble())
                                            put("useGradient", sh.useGradient)
                                            put("gradientEndArgb", sh.gradientEndArgb)
                                            put("gradientType", sh.gradientType.name)
                                            put("gradientAngleDeg", sh.gradientAngleDeg.toDouble())
                                        })
                                    }
                                })
                                put("texts", JSONArray().apply {
                                    layer.texts.forEach { tx ->
                                        put(JSONObject().apply {
                                            put("id", tx.id)
                                            put("text", tx.text)
                                            put("x", tx.x.toDouble())
                                            put("y", tx.y.toDouble())
                                            put("fontSizeSp", tx.fontSizeSp.toDouble())
                                            put("fontFamily", tx.fontFamily)
                                            put("bold", tx.bold)
                                            put("align", tx.align.name)
                                            put("lineSpacing", tx.lineSpacing.toDouble())
                                            put("colorArgb", tx.colorArgb)
                                            put("rotationDeg", tx.rotationDeg.toDouble())
                                        })
                                    }
                                })
                                put("paths", JSONArray().apply {
                                    layer.paths.forEach { bp ->
                                        put(JSONObject().apply {
                                            put("id", bp.id)
                                            put("nodeType", bp.nodeType.name)
                                            put("closed", bp.closed)
                                            put("strokeArgb", bp.strokeArgb)
                                            put("fillArgb", bp.fillArgb ?: JSONObject.NULL)
                                            put("strokeWidth", bp.strokeWidth.toDouble())
                                            put("nodes", JSONArray().apply {
                                                bp.nodes.forEach { n ->
                                                    put(JSONObject().put("x", n.x.toDouble()).put("y", n.y.toDouble()))
                                                }
                                            })
                                        })
                                    }
                                })
                                if (layer.images.isNotEmpty()) {
                                    put("images", JSONArray().apply {
                                        layer.images.forEach { img ->
                                            put(JSONObject().apply {
                                                put("id", img.id)
                                                put("label", img.label)
                                                put("filePath", img.filePath)
                                                put("x", img.x.toDouble())
                                                put("y", img.y.toDouble())
                                                put("width", img.width.toDouble())
                                                put("height", img.height.toDouble())
                                                put("rotationDeg", img.rotationDeg.toDouble())
                                                put("opacity", img.opacity.toDouble())
                                            })
                                        }
                                    })
                                }
                            })
                        }
                    })
                })
            }
        })
    }

    private fun decode2DState(obj: JSONObject): Workspace2DDocument {
        val framesArr = obj.optJSONArray("frames")
        val frames = mutableListOf<Frame2D>()
        if (framesArr != null) {
            for (i in 0 until framesArr.length()) {
                val fObj = framesArr.getJSONObject(i)
                val layersArr = fObj.optJSONArray("layers") ?: JSONArray()
                val layers = mutableListOf<Layer2D>()
                for (j in 0 until layersArr.length()) {
                    val lObj = layersArr.getJSONObject(j)
                    val strokes = mutableListOf<Stroke2D>()
                    val stArr = lObj.optJSONArray("strokes") ?: JSONArray()
                    for (k in 0 until stArr.length()) {
                        val sObj = stArr.getJSONObject(k)
                        val ptsArr = sObj.optJSONArray("points") ?: JSONArray()
                        val pts = List(ptsArr.length()) { pIdx ->
                            val p = ptsArr.getJSONObject(pIdx)
                            Point2D(p.optDouble("x", 0.0).toFloat(), p.optDouble("y", 0.0).toFloat())
                        }
                        strokes += Stroke2D(
                            id = sObj.getString("id"),
                            points = pts,
                            colorArgb = sObj.optLong("colorArgb", 0xFF38BDF8),
                            width = sObj.optDouble("width", 8.0).toFloat(),
                            opacity = sObj.optDouble("opacity", 1.0).toFloat(),
                            hardness = sObj.optDouble("hardness", 0.85).toFloat(),
                            isEraser = sObj.optBoolean("isEraser", false)
                        )
                    }
                    val shapes = mutableListOf<ShapeElement2D>()
                    val shArr = lObj.optJSONArray("shapes") ?: JSONArray()
                    for (k in 0 until shArr.length()) {
                        val shObj = shArr.getJSONObject(k)
                        shapes += ShapeElement2D(
                            id = shObj.getString("id"),
                            kind = enumOrDefault(shObj.optString("kind"), ShapeKind2D.RECTANGLE),
                            x = shObj.optDouble("x", 0.0).toFloat(),
                            y = shObj.optDouble("y", 0.0).toFloat(),
                            width = shObj.optDouble("width", 120.0).toFloat(),
                            height = shObj.optDouble("height", 120.0).toFloat(),
                            rotationDeg = shObj.optDouble("rotationDeg", 0.0).toFloat(),
                            fillArgb = shObj.optLong("fillArgb", 0xFF38BDF8),
                            strokeArgb = shObj.optLong("strokeArgb", 0xFFE6EDF3),
                            strokeWidth = shObj.optDouble("strokeWidth", 3.0).toFloat(),
                            cornerRadius = shObj.optDouble("cornerRadius", 0.0).toFloat(),
                            sides = shObj.optInt("sides", 6),
                            opacity = shObj.optDouble("opacity", 1.0).toFloat(),
                            useGradient = shObj.optBoolean("useGradient", false),
                            gradientEndArgb = shObj.optLong("gradientEndArgb", 0xFF818CF8),
                            gradientType = enumOrDefault(shObj.optString("gradientType"), GradientType2D.LINEAR),
                            gradientAngleDeg = shObj.optDouble("gradientAngleDeg", 45.0).toFloat()
                        )
                    }
                    val texts = mutableListOf<TextElement2D>()
                    val txArr = lObj.optJSONArray("texts") ?: JSONArray()
                    for (k in 0 until txArr.length()) {
                        val tObj = txArr.getJSONObject(k)
                        texts += TextElement2D(
                            id = tObj.getString("id"),
                            text = tObj.optString("text", "Text"),
                            x = tObj.optDouble("x", 0.0).toFloat(),
                            y = tObj.optDouble("y", 0.0).toFloat(),
                            fontSizeSp = tObj.optDouble("fontSizeSp", 36.0).toFloat(),
                            fontFamily = tObj.optString("fontFamily", "Inter"),
                            bold = tObj.optBoolean("bold", false),
                            align = enumOrDefault(tObj.optString("align"), TextAlign2D.LEFT),
                            lineSpacing = tObj.optDouble("lineSpacing", 1.2).toFloat(),
                            colorArgb = tObj.optLong("colorArgb", 0xFFE6EDF3),
                            rotationDeg = tObj.optDouble("rotationDeg", 0.0).toFloat()
                        )
                    }
                    val paths = mutableListOf<BezierPath2D>()
                    val bpArr = lObj.optJSONArray("paths") ?: JSONArray()
                    for (k in 0 until bpArr.length()) {
                        val bObj = bpArr.getJSONObject(k)
                        val nArr = bObj.optJSONArray("nodes") ?: JSONArray()
                        val nodes = List(nArr.length()) { nIdx ->
                            val n = nArr.getJSONObject(nIdx)
                            Point2D(n.optDouble("x", 0.0).toFloat(), n.optDouble("y", 0.0).toFloat())
                        }
                        paths += BezierPath2D(
                            id = bObj.getString("id"),
                            nodes = nodes,
                            nodeType = enumOrDefault(bObj.optString("nodeType"), BezierNodeType.SMOOTH),
                            closed = bObj.optBoolean("closed", false),
                            strokeArgb = bObj.optLong("strokeArgb", 0xFF38BDF8),
                            fillArgb = if (bObj.isNull("fillArgb")) null else bObj.optLong("fillArgb"),
                            strokeWidth = bObj.optDouble("strokeWidth", 3.0).toFloat()
                        )
                    }
                    val images = mutableListOf<RasterImageElement2D>()
                    val imgArr = lObj.optJSONArray("images")
                    if (imgArr != null) {
                        for (k in 0 until imgArr.length()) {
                            val imObj = imgArr.getJSONObject(k)
                            images += RasterImageElement2D(
                                id = imObj.getString("id"),
                                label = imObj.optString("label", imObj.optString("name", "Image ${k + 1}")),
                                filePath = imObj.optString("filePath", ""),
                                x = imObj.optDouble("x", 0.0).toFloat(),
                                y = imObj.optDouble("y", 0.0).toFloat(),
                                width = imObj.optDouble("width", 256.0).toFloat(),
                                height = imObj.optDouble("height", 256.0).toFloat(),
                                rotationDeg = imObj.optDouble("rotationDeg", 0.0).toFloat(),
                                opacity = imObj.optDouble("opacity", 1.0).toFloat()
                            )
                        }
                    }
                    layers += Layer2D(
                        id = lObj.getString("id"),
                        name = lObj.optString("name", "Layer ${j + 1}"),
                        isVisible = lObj.optBoolean("isVisible", true),
                        isLocked = lObj.optBoolean("isLocked", false),
                        opacity = lObj.optDouble("opacity", 1.0).toFloat(),
                        blendMode = enumOrDefault(lObj.optString("blendMode"), BlendMode2D.NORMAL),
                        isGroup = lObj.optBoolean("isGroup", false),
                        isClippingMask = lObj.optBoolean("isClippingMask", false),
                        strokes = strokes,
                        shapes = shapes,
                        texts = texts,
                        paths = paths,
                        images = images
                    )
                }
                frames += Frame2D(
                    id = fObj.getString("id"),
                    name = fObj.optString("name", "Frame ${i + 1}"),
                    durationMs = fObj.optInt("durationMs", 100),
                    layers = layers.ifEmpty { listOf(Layer2D(id = "layer_1", name = "Layer 1")) }
                )
            }
        }
        return Workspace2DDocument(
            frames = frames.ifEmpty { Workspace2DDocument().frames },
            currentFrameIndex = obj.optInt("currentFrameIndex", 0),
            activeLayerId = obj.optString("activeLayerId", "layer_1"),
            showGrid = obj.optBoolean("showGrid", true),
            showRulers = obj.optBoolean("showRulers", true),
            showGuides = obj.optBoolean("showGuides", true),
            snapToGrid = obj.optBoolean("snapToGrid", false),
            onionSkinPrev = obj.optBoolean("onionSkinPrev", true),
            onionSkinNext = obj.optBoolean("onionSkinNext", false),
            onionSkinOpacity = obj.optDouble("onionSkinOpacity", 0.35).toFloat(),
            playbackFps = obj.optInt("playbackFps", 12),
            loopPlayback = obj.optBoolean("loopPlayback", true)
        )
    }

    private fun encode3DState(s: Workspace3DDocument): JSONObject = JSONObject().apply {
        put("activeClipId", s.activeClipId)
        put("currentFrame", s.currentFrame)
        put("startFrame", s.startFrame)
        put("endFrame", s.endFrame)
        put("fps", s.fps)
        put("loopPlayback", s.loopPlayback)
        put("displayMode", s.displayMode.name)
        put("showGrid", s.showGrid)
        put("showAxes", s.showAxes)
        put("showNormals", s.showNormals)
        put("pivotMode", s.pivotMode.name)
        put("snapMode", s.snapMode.name)
        put("camera", JSONObject().apply {
            put("targetX", s.camera.targetX)
            put("targetY", s.camera.targetY)
            put("targetZ", s.camera.targetZ)
            put("yawDeg", s.camera.yawDeg.toDouble())
            put("pitchDeg", s.camera.pitchDeg.toDouble())
            put("distance", s.camera.distance)
            put("orthoScale", s.camera.orthoScale)
            put("fovDeg", s.camera.fovDeg.toDouble())
            put("projection", s.camera.projection.name)
        })
        put("largeWorld", JSONObject().apply {
            put("chunkSizeMeters", s.largeWorld.chunkSizeMeters)
            put("floatingOriginEnabled", s.largeWorld.floatingOriginEnabled)
            put("originRebaseThresholdMeters", s.largeWorld.originRebaseThresholdMeters)
            put("frustumCullingEnabled", s.largeWorld.frustumCullingEnabled)
            put("occlusionCullingEnabled", s.largeWorld.occlusionCullingEnabled)
            put("lodEnabled", s.largeWorld.lodEnabled)
            put("gpuInstancingEnabled", s.largeWorld.gpuInstancingEnabled)
            put("customRenderDistanceMeters", s.largeWorld.customRenderDistanceMeters ?: JSONObject.NULL)
        })
        put("environment", JSONObject().apply {
            put("backgroundArgb", s.environment.backgroundArgb)
            put("ambientStrength", s.environment.ambientStrength.toDouble())
            put("renderQuality", s.environment.renderQuality)
            put("renderResolution", s.environment.renderResolution)
            put("renderSamples", s.environment.renderSamples)
            put("transparentBackground", s.environment.transparentBackground)
        })
        put("materials", JSONArray().apply {
            s.materials.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("name", m.name)
                    put("baseColorArgb", m.baseColorArgb)
                    put("alpha", m.alpha.toDouble())
                    put("metallic", m.metallic.toDouble())
                    put("roughness", m.roughness.toDouble())
                    put("specular", m.specular.toDouble())
                    put("emissionArgb", m.emissionArgb)
                    put("emissionStrength", m.emissionStrength.toDouble())
                    put("textureResolution", m.textureResolution)
                    put("uvChannel", m.uvChannel)
                })
            }
        })
        put("objects", JSONArray().apply {
            s.objects.forEach { o -> put(encodeSceneObject(o)) }
        })
        put("keyframes", JSONArray().apply {
            s.keyframes.forEach { kf ->
                put(JSONObject().apply {
                    put("id", kf.id)
                    put("objectId", kf.objectId)
                    put("frame", kf.frame)
                    put("locX", kf.locX)
                    put("locY", kf.locY)
                    put("locZ", kf.locZ)
                    put("rotX", kf.rotX.toDouble())
                    put("rotY", kf.rotY.toDouble())
                    put("rotZ", kf.rotZ.toDouble())
                    put("scaleX", kf.scaleX)
                    put("scaleY", kf.scaleY)
                    put("scaleZ", kf.scaleZ)
                    put("interpolation", kf.interpolation.name)
                })
            }
        })
        put("clips", JSONArray().apply {
            s.clips.forEach { clip ->
                put(JSONObject().apply {
                    put("id", clip.id)
                    put("name", clip.name)
                    put("startFrame", clip.startFrame)
                    put("endFrame", clip.endFrame)
                })
            }
        })
    }

    private fun decode3DState(obj: JSONObject): Workspace3DDocument {
        val camObj = obj.optJSONObject("camera")
        val camera = if (camObj != null) {
            Camera3DState(
                targetX = camObj.optDouble("targetX", 0.0),
                targetY = camObj.optDouble("targetY", 0.0),
                targetZ = camObj.optDouble("targetZ", 0.0),
                yawDeg = camObj.optDouble("yawDeg", 38.0).toFloat(),
                pitchDeg = camObj.optDouble("pitchDeg", 26.0).toFloat(),
                distance = camObj.optDouble("distance", 7.5),
                orthoScale = camObj.optDouble("orthoScale", 4.5),
                fovDeg = camObj.optDouble("fovDeg", 48.0).toFloat(),
                projection = enumOrDefault(camObj.optString("projection"), ProjectionMode.PERSPECTIVE)
            )
        } else Camera3DState()

        val lwObj = obj.optJSONObject("largeWorld")
        val largeWorld = if (lwObj != null) {
            LargeWorldSettings(
                chunkSizeMeters = lwObj.optDouble("chunkSizeMeters", 256.0),
                floatingOriginEnabled = lwObj.optBoolean("floatingOriginEnabled", true),
                originRebaseThresholdMeters = lwObj.optDouble("originRebaseThresholdMeters", 512.0),
                frustumCullingEnabled = lwObj.optBoolean("frustumCullingEnabled", true),
                occlusionCullingEnabled = lwObj.optBoolean("occlusionCullingEnabled", true),
                lodEnabled = lwObj.optBoolean("lodEnabled", true),
                gpuInstancingEnabled = lwObj.optBoolean("gpuInstancingEnabled", true),
                customRenderDistanceMeters = if (lwObj.isNull("customRenderDistanceMeters")) null else lwObj.optDouble("customRenderDistanceMeters")
            )
        } else LargeWorldSettings()

        val envObj = obj.optJSONObject("environment")
        val environment = if (envObj != null) {
            Environment3DState(
                backgroundArgb = envObj.optLong("backgroundArgb", 0xFF303030),
                ambientStrength = envObj.optDouble("ambientStrength", 0.45).toFloat(),
                renderQuality = envObj.optString("renderQuality", "Preview"),
                renderResolution = envObj.optString("renderResolution", "1920x1080"),
                renderSamples = envObj.optInt("renderSamples", 32),
                transparentBackground = envObj.optBoolean("transparentBackground", false)
            )
        } else Environment3DState()

        val matArr = obj.optJSONArray("materials") ?: JSONArray()
        val materials = List(matArr.length()) { i ->
            val m = matArr.getJSONObject(i)
            MaterialSlot3D(
                id = m.getString("id"),
                name = m.optString("name", "Material ${i + 1}"),
                baseColorArgb = m.optLong("baseColorArgb", 0xFFB8B8B8),
                alpha = m.optDouble("alpha", 1.0).toFloat(),
                metallic = m.optDouble("metallic", 0.1).toFloat(),
                roughness = m.optDouble("roughness", 0.55).toFloat(),
                specular = m.optDouble("specular", 0.5).toFloat(),
                emissionArgb = m.optLong("emissionArgb", 0xFF000000),
                emissionStrength = m.optDouble("emissionStrength", 0.0).toFloat(),
                textureResolution = m.optString("textureResolution", "1K"),
                uvChannel = m.optInt("uvChannel", 0)
            )
        }

        val objArr = obj.optJSONArray("objects") ?: JSONArray()
        val objects = List(objArr.length()) { i -> decodeSceneObject(objArr.getJSONObject(i), i) }

        val kfArr = obj.optJSONArray("keyframes") ?: JSONArray()
        val keyframes = List(kfArr.length()) { i ->
            val k = kfArr.getJSONObject(i)
            Keyframe3D(
                id = k.getString("id"),
                objectId = k.getString("objectId"),
                frame = k.getInt("frame"),
                locX = k.optDouble("locX", 0.0),
                locY = k.optDouble("locY", 0.0),
                locZ = k.optDouble("locZ", 0.0),
                rotX = k.optDouble("rotX", 0.0).toFloat(),
                rotY = k.optDouble("rotY", 0.0).toFloat(),
                rotZ = k.optDouble("rotZ", 0.0).toFloat(),
                scaleX = k.optDouble("scaleX", 1.0),
                scaleY = k.optDouble("scaleY", 1.0),
                scaleZ = k.optDouble("scaleZ", 1.0),
                interpolation = enumOrDefault(k.optString("interpolation"), KeyframeInterpolation.BEZIER)
            )
        }

        val clipsArr = obj.optJSONArray("clips") ?: JSONArray()
        val clips = List(clipsArr.length()) { i ->
            val c = clipsArr.getJSONObject(i)
            AnimationClip3D(
                id = c.getString("id"),
                name = c.optString("name", "Action_${i + 1}"),
                startFrame = c.optInt("startFrame", 1),
                endFrame = c.optInt("endFrame", 120)
            )
        }.ifEmpty { listOf(AnimationClip3D("clip_1", "Action_01", 1, 120)) }

        return Workspace3DDocument(
            objects = objects,
            materials = materials,
            keyframes = keyframes,
            clips = clips,
            activeClipId = obj.optString("activeClipId", clips.first().id),
            currentFrame = obj.optInt("currentFrame", 1),
            startFrame = obj.optInt("startFrame", 1),
            endFrame = obj.optInt("endFrame", 120),
            fps = obj.optInt("fps", 24),
            loopPlayback = obj.optBoolean("loopPlayback", true),
            displayMode = enumOrDefault(obj.optString("displayMode"), ViewportDisplayMode.SOLID),
            showGrid = obj.optBoolean("showGrid", true),
            showAxes = obj.optBoolean("showAxes", true),
            showNormals = obj.optBoolean("showNormals", false),
            pivotMode = enumOrDefault(obj.optString("pivotMode"), PivotMode.MEDIAN_POINT),
            snapMode = enumOrDefault(obj.optString("snapMode"), SnapMode.NONE),
            camera = camera,
            environment = environment,
            largeWorld = largeWorld
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T {
        if (name.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }

    fun encodeSceneObjectJson(obj: SceneObject3D): String = encodeSceneObject(obj).toString()

    fun decodeSceneObjectJson(json: String): SceneObject3D = decodeSceneObject(JSONObject(json), 0)

    private fun encodeSceneObject(o: SceneObject3D): JSONObject = JSONObject().apply {
        put("id", o.id)
        put("name", o.name)
        put("kind", o.kind.name)
        put("primitiveType", o.primitiveType?.name ?: JSONObject.NULL)
        put("paramA", o.paramA.toDouble())
        put("paramB", o.paramB)
        put("collection", o.collection)
        put("parentId", o.parentId ?: JSONObject.NULL)
        put("isVisible", o.isVisible)
        put("isLocked", o.isLocked)
        put("materialId", o.materialId ?: JSONObject.NULL)
        put("vertexOffsetScale", o.vertexOffsetScale.toDouble())
        put("taperFactor", o.taperFactor.toDouble())
        put("extraSubdivisions", o.extraSubdivisions)
        put("instanceCount", o.instanceCount)
        put("instanceSpacing", o.instanceSpacing)
        put("lodBias", o.lodBias.toDouble())
        put("pivotX", o.pivotX.toDouble())
        put("pivotY", o.pivotY.toDouble())
        put("pivotZ", o.pivotZ.toDouble())
        put("isCompoundGroup", o.isCompoundGroup)
        if (o.joinedSourceSnapshots.isNotEmpty()) {
            put("joinedSourceSnapshots", JSONArray(o.joinedSourceSnapshots))
        }
        o.primitiveParams?.let { pp ->
            put("primitiveParams", JSONObject().apply {
                put("width", pp.width.toDouble())
                put("height", pp.height.toDouble())
                put("depth", pp.depth.toDouble())
                put("radius", pp.radius.toDouble())
                put("innerRadius", pp.innerRadius.toDouble())
                put("segments", pp.segments)
                put("rings", pp.rings)
                put("resolution", pp.resolution)
                put("subdivisions", pp.subdivisions)
                put("sides", pp.sides)
                if (pp.polygonPoints.isNotEmpty()) {
                    put("polygonPoints", JSONArray(pp.polygonPoints.map { it.toDouble() }))
                }
            })
        }
        o.curveData?.let { cd ->
            put("curveData", JSONObject().apply {
                put("splineType", cd.splineType.name)
                put("closed", cd.closed)
                put("resolution", cd.resolution)
                put("extrudeDepth", cd.extrudeDepth.toDouble())
                put("bevelRadius", cd.bevelRadius.toDouble())
                put("bevelResolution", cd.bevelResolution)
                put("points", JSONArray().apply {
                    cd.points.forEach { pt ->
                        put(JSONObject().apply {
                            put("x", pt.x.toDouble()); put("y", pt.y.toDouble()); put("z", pt.z.toDouble())
                            put("hInX", pt.handleInX.toDouble()); put("hInY", pt.handleInY.toDouble()); put("hInZ", pt.handleInZ.toDouble())
                            put("hOutX", pt.handleOutX.toDouble()); put("hOutY", pt.handleOutY.toDouble()); put("hOutZ", pt.handleOutZ.toDouble())
                            put("weight", pt.weight.toDouble())
                        })
                    }
                })
            })
        }
        put("transform", JSONObject().apply {
            put("locX", o.transform.locX)
            put("locY", o.transform.locY)
            put("locZ", o.transform.locZ)
            put("rotX", o.transform.rotX.toDouble())
            put("rotY", o.transform.rotY.toDouble())
            put("rotZ", o.transform.rotZ.toDouble())
            put("scaleX", o.transform.scaleX)
            put("scaleY", o.transform.scaleY)
            put("scaleZ", o.transform.scaleZ)
        })
        put("modifiers", JSONArray().apply {
            o.modifiers.forEach { mod ->
                put(JSONObject().apply {
                    put("id", mod.id)
                    put("type", mod.type.name)
                    put("enabled", mod.enabled)
                    put("paramInt", mod.paramInt)
                    put("paramFloat", mod.paramFloat.toDouble())
                    put("axis", mod.axis)
                    put("paramFloat2", mod.paramFloat2.toDouble())
                    put("paramInt2", mod.paramInt2)
                    put("targetObjectId", mod.targetObjectId ?: JSONObject.NULL)
                    put("mode", mod.mode)
                    put("subMode", mod.subMode)
                })
            }
        })
        o.lightProps?.let { lp ->
            put("lightProps", JSONObject().apply {
                put("lightType", lp.lightType.name)
                put("colorArgb", lp.colorArgb)
                put("intensity", lp.intensity.toDouble())
                put("sizeRadius", lp.sizeRadius.toDouble())
                put("spotAngleDeg", lp.spotAngleDeg.toDouble())
                put("castShadows", lp.castShadows)
            })
        }
        o.cameraProps?.let { cp ->
            put("cameraProps", JSONObject().apply {
                put("projection", cp.projection.name)
                put("focalLengthMm", cp.focalLengthMm.toDouble())
                put("fovDeg", cp.fovDeg.toDouble())
                put("clipNear", cp.clipNear.toDouble())
                put("clipFar", cp.clipFar.toDouble())
            })
        }
        o.customMesh?.let { cm ->
            put("customMesh", encodeCustomMesh(cm))
        }
    }

    private fun decodeSceneObject(o: JSONObject, index: Int): SceneObject3D {
        val tObj = o.optJSONObject("transform")
        val transform = if (tObj != null) {
            Transform3D(
                locX = tObj.optDouble("locX", 0.0),
                locY = tObj.optDouble("locY", 0.0),
                locZ = tObj.optDouble("locZ", 0.0),
                rotX = tObj.optDouble("rotX", 0.0).toFloat(),
                rotY = tObj.optDouble("rotY", 0.0).toFloat(),
                rotZ = tObj.optDouble("rotZ", 0.0).toFloat(),
                scaleX = tObj.optDouble("scaleX", 1.0),
                scaleY = tObj.optDouble("scaleY", 1.0),
                scaleZ = tObj.optDouble("scaleZ", 1.0)
            )
        } else Transform3D()

        val modArr = o.optJSONArray("modifiers") ?: JSONArray()
        val modifiers = List(modArr.length()) { mIdx ->
            val m = modArr.getJSONObject(mIdx)
            val tgtStr = m.optString("targetObjectId", "")
            Modifier3D(
                id = m.getString("id"),
                type = enumOrDefault(m.optString("type"), ModifierType.MIRROR),
                enabled = m.optBoolean("enabled", true),
                paramInt = m.optInt("paramInt", 2),
                paramFloat = m.optDouble("paramFloat", 0.25).toFloat(),
                axis = m.optString("axis", "X"),
                paramFloat2 = m.optDouble("paramFloat2", 0.0).toFloat(),
                paramInt2 = m.optInt("paramInt2", 1),
                targetObjectId = if (tgtStr.isNotEmpty() && tgtStr != "null") tgtStr else null,
                mode = m.optString("mode", ""),
                subMode = m.optString("subMode", "")
            )
        }

        val lpObj = o.optJSONObject("lightProps")
        val lightProps = lpObj?.let {
            LightProperties3D(
                lightType = enumOrDefault(it.optString("lightType"), LightType.POINT),
                colorArgb = it.optLong("colorArgb", 0xFFFFF7ED),
                intensity = it.optDouble("intensity", 1.5).toFloat(),
                sizeRadius = it.optDouble("sizeRadius", 0.5).toFloat(),
                spotAngleDeg = it.optDouble("spotAngleDeg", 45.0).toFloat(),
                castShadows = it.optBoolean("castShadows", true)
            )
        }

        val cpObj = o.optJSONObject("cameraProps")
        val cameraProps = cpObj?.let {
            CameraObjectProperties3D(
                projection = enumOrDefault(it.optString("projection"), ProjectionMode.PERSPECTIVE),
                focalLengthMm = it.optDouble("focalLengthMm", 35.0).toFloat(),
                fovDeg = it.optDouble("fovDeg", 50.0).toFloat(),
                clipNear = it.optDouble("clipNear", 0.1).toFloat(),
                clipFar = it.optDouble("clipFar", 50_000.0).toFloat()
            )
        }

        val ppObj = o.optJSONObject("primitiveParams")
        val primitiveParams = ppObj?.let { pp ->
            val ptsArr = pp.optJSONArray("polygonPoints")
            val polyPts = if (ptsArr != null) List(ptsArr.length()) { k -> ptsArr.optDouble(k, 0.0).toFloat() } else emptyList()
            PrimitiveParams(
                width = pp.optDouble("width", 1.5).toFloat(),
                height = pp.optDouble("height", 1.5).toFloat(),
                depth = pp.optDouble("depth", 1.5).toFloat(),
                radius = pp.optDouble("radius", 1.0).toFloat(),
                innerRadius = pp.optDouble("innerRadius", 0.65).toFloat(),
                segments = pp.optInt("segments", 20),
                rings = pp.optInt("rings", 12),
                resolution = pp.optInt("resolution", 4),
                subdivisions = pp.optInt("subdivisions", 1),
                sides = pp.optInt("sides", 6),
                polygonPoints = polyPts
            )
        }

        val cdObj = o.optJSONObject("curveData")
        val curveData = cdObj?.let { cd ->
            val ptsArr = cd.optJSONArray("points") ?: JSONArray()
            val pts = List(ptsArr.length()) { k ->
                val p = ptsArr.getJSONObject(k)
                val px = p.optDouble("x", 0.0).toFloat()
                val py = p.optDouble("y", 0.0).toFloat()
                val pz = p.optDouble("z", 0.0).toFloat()
                CurveControlPoint(
                    x = px, y = py, z = pz,
                    handleInX = p.optDouble("hInX", px - 0.35).toFloat(),
                    handleInY = p.optDouble("hInY", py.toDouble()).toFloat(),
                    handleInZ = p.optDouble("hInZ", pz.toDouble()).toFloat(),
                    handleOutX = p.optDouble("hOutX", px + 0.35).toFloat(),
                    handleOutY = p.optDouble("hOutY", py.toDouble()).toFloat(),
                    handleOutZ = p.optDouble("hOutZ", pz.toDouble()).toFloat(),
                    weight = p.optDouble("weight", 1.0).toFloat()
                )
            }
            CurveData(
                splineType = enumOrDefault(cd.optString("splineType"), CurveSplineType.BEZIER),
                points = pts,
                closed = cd.optBoolean("closed", false),
                resolution = cd.optInt("resolution", 12),
                extrudeDepth = cd.optDouble("extrudeDepth", 0.0).toFloat(),
                bevelRadius = cd.optDouble("bevelRadius", 0.08).toFloat(),
                bevelResolution = cd.optInt("bevelResolution", 6)
            )
        }

        val snapArr = o.optJSONArray("joinedSourceSnapshots")
        val joinedSnapshots = if (snapArr != null) List(snapArr.length()) { idx -> snapArr.optString(idx) } else emptyList()

        val primName = o.optString("primitiveType", "")
        val parentStr = o.optString("parentId", "")
        val matStr = o.optString("materialId", "")
        val customMesh = o.optJSONObject("customMesh")?.let { decodeCustomMesh(it) }
        return SceneObject3D(
            id = o.getString("id"),
            name = o.optString("name", "Object ${index + 1}"),
            kind = enumOrDefault(o.optString("kind"), ObjectKind3D.MESH),
            primitiveType = if (primName.isNotEmpty() && primName != "null") runCatching { PrimitiveType.valueOf(primName) }.getOrNull() else null,
            paramA = o.optDouble("paramA", 1.0).toFloat(),
            paramB = o.optInt("paramB", 16),
            collection = o.optString("collection", "Scene Collection"),
            parentId = if (parentStr.isNotEmpty() && parentStr != "null") parentStr else null,
            isVisible = o.optBoolean("isVisible", true),
            isLocked = o.optBoolean("isLocked", false),
            transform = transform,
            materialId = if (matStr.isNotEmpty() && matStr != "null") matStr else null,
            modifiers = modifiers,
            lightProps = lightProps,
            cameraProps = cameraProps,
            vertexOffsetScale = o.optDouble("vertexOffsetScale", 0.0).toFloat(),
            taperFactor = o.optDouble("taperFactor", 0.0).toFloat(),
            extraSubdivisions = o.optInt("extraSubdivisions", 0),
            instanceCount = o.optInt("instanceCount", 1),
            instanceSpacing = o.optDouble("instanceSpacing", 4.0),
            lodBias = o.optDouble("lodBias", 1.0).toFloat(),
            customMesh = customMesh,
            primitiveParams = primitiveParams,
            curveData = curveData,
            pivotX = o.optDouble("pivotX", 0.0).toFloat(),
            pivotY = o.optDouble("pivotY", 0.0).toFloat(),
            pivotZ = o.optDouble("pivotZ", 0.0).toFloat(),
            isCompoundGroup = o.optBoolean("isCompoundGroup", false),
            joinedSourceSnapshots = joinedSnapshots
        )
    }

    private fun encodeCustomMesh(cm: CustomMeshData): JSONObject = JSONObject().apply {
        put("meshId", cm.meshId)
        put("geometryRevision", cm.geometryRevision)
        put("doubleSided", cm.doubleSided)
        put("sourceSummary", cm.sourceSummary)
        put("symmetryAxis", cm.symmetryAxis)
        put("symmetryScore", cm.symmetryScore.toDouble())
        put("verticesB64", floatArrayToBase64(cm.vertices))
        put("normalsB64", floatArrayToBase64(cm.normals))
        put("triangleIndicesB64", shortArrayToBase64(cm.triangleIndices))
        put("wireIndicesB64", shortArrayToBase64(cm.wireIndices))
        cm.vertexColors?.let { put("vertexColorsB64", floatArrayToBase64(it)) }
        cm.uvs?.let { put("uvsB64", floatArrayToBase64(it)) }
        cm.polyCounts?.let { put("polyCountsB64", intArrayToBase64(it)) }
        cm.polyIndices?.let { put("polyIndicesB64", intArrayToBase64(it)) }
        cm.creaseEdges?.let { put("creaseEdgesB64", longArrayToBase64(it)) }
        cm.creaseWeights?.let { put("creaseWeightsB64", floatArrayToBase64(it)) }
        cm.vertexCreases?.let { put("vertexCreasesB64", floatArrayToBase64(it)) }
        cm.sculptMask?.let { put("sculptMaskB64", floatArrayToBase64(it)) }
    }

    private fun decodeCustomMesh(obj: JSONObject): CustomMeshData? {
        val verts = base64ToFloatArray(obj.optString("verticesB64", ""))
        val tris = base64ToShortArray(obj.optString("triangleIndicesB64", ""))
        if (verts.isEmpty() || tris.isEmpty()) return null
        val norms = base64ToFloatArray(obj.optString("normalsB64", ""))
        val wires = base64ToShortArray(obj.optString("wireIndicesB64", ""))
        val colors = obj.optString("vertexColorsB64", "").takeIf { it.isNotEmpty() }?.let { base64ToFloatArray(it) }
        val uvs = obj.optString("uvsB64", "").takeIf { it.isNotEmpty() }?.let { base64ToFloatArray(it) }
        val polyCounts = obj.optString("polyCountsB64", "").takeIf { it.isNotEmpty() }?.let { base64ToIntArray(it) }
        val polyIndices = obj.optString("polyIndicesB64", "").takeIf { it.isNotEmpty() }?.let { base64ToIntArray(it) }
        val creaseEdges = obj.optString("creaseEdgesB64", "").takeIf { it.isNotEmpty() }?.let { base64ToLongArray(it) }
        val creaseWeights = obj.optString("creaseWeightsB64", "").takeIf { it.isNotEmpty() }?.let { base64ToFloatArray(it) }
        val vertexCreases = obj.optString("vertexCreasesB64", "").takeIf { it.isNotEmpty() }?.let { base64ToFloatArray(it) }
        val sculptMask = obj.optString("sculptMaskB64", "").takeIf { it.isNotEmpty() }?.let { base64ToFloatArray(it) }
        return CustomMeshData(
            meshId = obj.optString("meshId", "cm_decoded"),
            vertices = verts,
            normals = norms,
            triangleIndices = tris,
            wireIndices = wires,
            vertexColors = colors?.takeIf { it.size == verts.size },
            doubleSided = obj.optBoolean("doubleSided", false),
            sourceSummary = obj.optString("sourceSummary", ""),
            symmetryAxis = obj.optString("symmetryAxis", "X"),
            symmetryScore = obj.optDouble("symmetryScore", 1.0).toFloat(),
            uvs = uvs?.takeIf { it.size == (verts.size / 3) * 2 },
            polyCounts = polyCounts,
            polyIndices = polyIndices,
            creaseEdges = creaseEdges,
            creaseWeights = creaseWeights,
            vertexCreases = vertexCreases,
            sculptMask = sculptMask?.takeIf { it.size == verts.size / 3 },
            geometryRevision = obj.optLong("geometryRevision", 0L)
        )
    }

    private fun floatArrayToBase64(arr: FloatArray): String {
        val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.asFloatBuffer().put(arr)
        return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
    }

    private fun base64ToFloatArray(b64: String): FloatArray {
        if (b64.isEmpty()) return FloatArray(0)
        val bytes = Base64.decode(b64, Base64.NO_WRAP)
        val fb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val out = FloatArray(fb.remaining())
        fb.get(out)
        return out
    }

    private fun shortArrayToBase64(arr: ShortArray): String {
        val bb = ByteBuffer.allocate(arr.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.asShortBuffer().put(arr)
        return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
    }

    private fun base64ToShortArray(b64: String): ShortArray {
        if (b64.isEmpty()) return ShortArray(0)
        val bytes = Base64.decode(b64, Base64.NO_WRAP)
        val sb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val out = ShortArray(sb.remaining())
        sb.get(out)
        return out
    }

    private fun intArrayToBase64(arr: IntArray): String {
        val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.asIntBuffer().put(arr)
        return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
    }

    private fun base64ToIntArray(b64: String): IntArray {
        if (b64.isEmpty()) return IntArray(0)
        val bytes = Base64.decode(b64, Base64.NO_WRAP)
        val ib = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        val out = IntArray(ib.remaining())
        ib.get(out)
        return out
    }

    private fun longArrayToBase64(arr: LongArray): String {
        val bb = ByteBuffer.allocate(arr.size * 8).order(ByteOrder.LITTLE_ENDIAN)
        bb.asLongBuffer().put(arr)
        return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
    }

    private fun base64ToLongArray(b64: String): LongArray {
        if (b64.isEmpty()) return LongArray(0)
        val bytes = Base64.decode(b64, Base64.NO_WRAP)
        val lb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer()
        val out = LongArray(lb.remaining())
        lb.get(out)
        return out
    }
}
