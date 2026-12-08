package com.heaven.studio.android.data.local

import android.util.Base64
import com.heaven.studio.android.domain.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

object AnimationJsonCodec {

    fun encodeShapeKeys(keys: List<ShapeKeySpec>): JSONArray = JSONArray().apply {
        keys.forEach { sk ->
            put(JSONObject().apply {
                put("id", sk.id)
                put("name", sk.name)
                put("weight", sk.weight.toDouble())
                put("minWeight", sk.minWeight.toDouble())
                put("maxWeight", sk.maxWeight.toDouble())
                put("muted", sk.muted)
                put("category", sk.category)
                if (sk.vertexIndices.isNotEmpty()) put("idxB64", intsToB64(sk.vertexIndices))
                if (sk.positionDeltas.isNotEmpty()) put("posB64", floatsToB64(sk.positionDeltas))
                if (sk.normalDeltas.isNotEmpty()) put("nrmB64", floatsToB64(sk.normalDeltas))
            })
        }
    }

    fun decodeShapeKeys(arr: JSONArray?): List<ShapeKeySpec> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ShapeKeySpec(
                id = o.getString("id"),
                name = o.optString("name", "Key_${i + 1}"),
                weight = o.optDouble("weight", 0.0).toFloat(),
                minWeight = o.optDouble("minWeight", 0.0).toFloat(),
                maxWeight = o.optDouble("maxWeight", 1.0).toFloat(),
                muted = o.optBoolean("muted", false),
                vertexIndices = o.optString("idxB64", "").takeIf { it.isNotEmpty() }?.let { b64ToInts(it) } ?: IntArray(0),
                positionDeltas = o.optString("posB64", "").takeIf { it.isNotEmpty() }?.let { b64ToFloats(it) } ?: FloatArray(0),
                normalDeltas = o.optString("nrmB64", "").takeIf { it.isNotEmpty() }?.let { b64ToFloats(it) } ?: FloatArray(0),
                category = o.optString("category", "Face")
            )
        }
    }

    fun encodeClipData(clip: AnimationClipData): JSONObject = JSONObject().apply {
        put("id", clip.id)
        put("name", clip.name)
        put("startFrame", clip.startFrame)
        put("endFrame", clip.endFrame)
        put("fps", clip.fps)
        put("loopEnabled", clip.loopEnabled)
        put("tracks", encodeTracks(clip.tracks))
        put("layers", JSONArray().apply { clip.layers.forEach { put(encodeLayer(it)) } })
        put("markers", JSONArray().apply {
            clip.markers.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id); put("frame", m.frame.toDouble()); put("name", m.name); put("colorArgb", m.colorArgb)
                })
            }
        })
        put("events", JSONArray().apply {
            clip.events.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id); put("frame", e.frame.toDouble()); put("name", e.name)
                    put("category", e.category); put("payload", e.payload)
                })
            }
        })
        put("visemeTracks", JSONArray().apply {
            clip.visemeTracks.forEach { vt ->
                put(JSONObject().apply {
                    put("id", vt.id); put("targetObjectId", vt.targetObjectId); put("muted", vt.muted)
                    put("keys", JSONArray().apply {
                        vt.keys.forEach { k ->
                            put(JSONObject().apply {
                                put("id", k.id); put("frame", k.frame.toDouble())
                                put("viseme", k.viseme.name); put("intensity", k.intensity.toDouble())
                                put("holdFrames", k.holdFrames.toDouble())
                            })
                        }
                    })
                })
            }
        })
        clip.audioTrack?.let { a ->
            put("audioTrack", JSONObject().apply {
                put("id", a.id); put("fileName", a.fileName); put("formatLabel", a.formatLabel)
                put("durationMs", a.durationMs); put("sampleRateHz", a.sampleRateHz); put("channels", a.channels)
                put("startOffsetFrame", a.startOffsetFrame.toDouble()); put("summary", a.summary)
                put("waveformPeaks", JSONArray().apply { a.waveformPeaks.forEach { put(it.toDouble()) } })
            })
        }
        put("rootMotionSettings", JSONObject().apply {
            val rm = clip.rootMotionSettings
            put("enabled", rm.enabled)
            put("rootBoneId", rm.rootBoneId ?: JSONObject.NULL)
            put("extractHorizontalTranslation", rm.extractHorizontalTranslation)
            put("extractVerticalTranslation", rm.extractVerticalTranslation)
            put("extractYawRotation", rm.extractYawRotation)
            put("strideScale", rm.strideScale.toDouble())
            put("applyOffsetToArmatureObject", rm.applyOffsetToArmatureObject)
        })
    }

    fun decodeClipData(o: JSONObject, idx: Int): AnimationClipData {
        val layersArr = o.optJSONArray("layers")
        val layers = if (layersArr != null && layersArr.length() > 0) {
            List(layersArr.length()) { i -> decodeLayer(layersArr.getJSONObject(i)) }
        } else listOf(AnimationLayer("layer_base", "Base Layer"))

        val markersArr = o.optJSONArray("markers") ?: JSONArray()
        val markers = List(markersArr.length()) { i ->
            val m = markersArr.getJSONObject(i)
            AnimationMarker(m.getString("id"), m.optDouble("frame", 1.0).toFloat(), m.optString("name", "M$i"), m.optLong("colorArgb", 0xFFF59E0BL))
        }

        val eventsArr = o.optJSONArray("events") ?: JSONArray()
        val events = List(eventsArr.length()) { i ->
            val e = eventsArr.getJSONObject(i)
            AnimationEvent(e.getString("id"), e.optDouble("frame", 1.0).toFloat(), e.optString("name", "Event"), e.optString("category", "Gameplay"), e.optString("payload", ""))
        }

        val vtArr = o.optJSONArray("visemeTracks") ?: JSONArray()
        val visemeTracks = List(vtArr.length()) { i ->
            val vt = vtArr.getJSONObject(i)
            val ks = vt.optJSONArray("keys") ?: JSONArray()
            VisemeTrack(
                id = vt.getString("id"),
                targetObjectId = vt.getString("targetObjectId"),
                muted = vt.optBoolean("muted", false),
                keys = List(ks.length()) { ki ->
                    val ko = ks.getJSONObject(ki)
                    VisemeKeyframe(
                        id = ko.getString("id"),
                        frame = ko.optDouble("frame", 1.0).toFloat(),
                        viseme = enumOrDefault(ko.optString("viseme"), VisemeId.REST),
                        intensity = ko.optDouble("intensity", 1.0).toFloat(),
                        holdFrames = ko.optDouble("holdFrames", 1.0).toFloat()
                    )
                }
            )
        }

        val audioObj = o.optJSONObject("audioTrack")
        val audio = audioObj?.let { a ->
            val pk = a.optJSONArray("waveformPeaks")
            AudioTrackRef(
                id = a.getString("id"),
                fileName = a.optString("fileName", "audio.wav"),
                formatLabel = a.optString("formatLabel", "WAV"),
                durationMs = a.optLong("durationMs", 0L),
                sampleRateHz = a.optInt("sampleRateHz", 44100),
                channels = a.optInt("channels", 1),
                startOffsetFrame = a.optDouble("startOffsetFrame", 1.0).toFloat(),
                waveformPeaks = if (pk != null) List(pk.length()) { pi -> pk.optDouble(pi, 0.0).toFloat() } else emptyList(),
                summary = a.optString("summary", "")
            )
        }

        val rmObj = o.optJSONObject("rootMotionSettings")
        val rm = if (rmObj != null) {
            RootMotionSettings(
                enabled = rmObj.optBoolean("enabled", false),
                rootBoneId = rmObj.optString("rootBoneId", "").takeIf { it.isNotEmpty() && it != "null" },
                extractHorizontalTranslation = rmObj.optBoolean("extractHorizontalTranslation", true),
                extractVerticalTranslation = rmObj.optBoolean("extractVerticalTranslation", false),
                extractYawRotation = rmObj.optBoolean("extractYawRotation", true),
                strideScale = rmObj.optDouble("strideScale", 1.0).toFloat(),
                applyOffsetToArmatureObject = rmObj.optBoolean("applyOffsetToArmatureObject", true)
            )
        } else RootMotionSettings()

        return AnimationClipData(
            id = o.getString("id"),
            name = o.optString("name", "Action_${idx + 1}"),
            startFrame = o.optInt("startFrame", 1),
            endFrame = o.optInt("endFrame", 120),
            fps = o.optInt("fps", 24),
            loopEnabled = o.optBoolean("loopEnabled", true),
            tracks = decodeTracks(o.optJSONArray("tracks")),
            layers = layers,
            markers = markers,
            events = events,
            visemeTracks = visemeTracks,
            audioTrack = audio,
            rootMotionSettings = rm
        )
    }

    private fun encodeLayer(l: AnimationLayer): JSONObject = JSONObject().apply {
        put("id", l.id); put("name", l.name); put("blendMode", l.blendMode.name)
        put("weight", l.weight.toDouble()); put("muted", l.muted); put("solo", l.solo); put("locked", l.locked)
        l.boneMask?.let { m ->
            put("boneMask", JSONObject().apply {
                put("id", m.id); put("name", m.name); put("preset", m.preset.name); put("invert", m.invert)
                put("includedBoneIds", JSONArray(m.includedBoneIds.toList()))
            })
        }
        put("tracks", encodeTracks(l.tracks))
    }

    private fun decodeLayer(o: JSONObject): AnimationLayer {
        val mObj = o.optJSONObject("boneMask")
        val mask = mObj?.let { m ->
            val bArr = m.optJSONArray("includedBoneIds") ?: JSONArray()
            BoneMask(
                id = m.getString("id"),
                name = m.optString("name", "Mask"),
                preset = enumOrDefault(m.optString("preset"), BodyRegionMaskPreset.FULL_BODY),
                includedBoneIds = (0 until bArr.length()).mapNotNull { i -> bArr.optString(i).takeIf { it.isNotBlank() } }.toSet(),
                invert = m.optBoolean("invert", false)
            )
        }
        return AnimationLayer(
            id = o.getString("id"),
            name = o.optString("name", "Layer"),
            blendMode = enumOrDefault(o.optString("blendMode"), AnimationBlendMode.OVERRIDE),
            weight = o.optDouble("weight", 1.0).toFloat(),
            muted = o.optBoolean("muted", false),
            solo = o.optBoolean("solo", false),
            locked = o.optBoolean("locked", false),
            boneMask = mask,
            tracks = decodeTracks(o.optJSONArray("tracks"))
        )
    }

    private fun encodeTracks(tracks: List<AnimationTrack>): JSONArray = JSONArray().apply {
        tracks.forEach { t ->
            put(JSONObject().apply {
                put("id", t.id); put("name", t.name); put("targetKind", t.targetKind.name)
                put("targetObjectId", t.targetObjectId); put("targetBoneId", t.targetBoneId ?: JSONObject.NULL)
                put("useQuat", t.useQuaternionRotation); put("muted", t.muted); put("locked", t.locked); put("expanded", t.expanded)
                put("channels", JSONArray().apply {
                    t.channels.forEach { ch ->
                        put(JSONObject().apply {
                            put("id", ch.id); put("property", ch.property.name)
                            put("subTargetId", ch.subTargetId ?: JSONObject.NULL)
                            put("preExtrap", ch.preExtrapolation.name); put("postExtrap", ch.postExtrapolation.name)
                            put("visible", ch.visible); put("muted", ch.muted); put("locked", ch.locked)
                            put("solo", ch.solo); put("colorArgb", ch.colorArgb)
                            put("keyframes", JSONArray().apply {
                                ch.keyframes.forEach { kf ->
                                    put(JSONObject().apply {
                                        put("id", kf.id); put("frame", kf.frame.toDouble()); put("value", kf.value.toDouble())
                                        put("interp", kf.interpolation.name); put("hMode", kf.handleMode.name)
                                        put("inX", kf.handleIn.x.toDouble()); put("inY", kf.handleIn.y.toDouble())
                                        put("outX", kf.handleOut.x.toDouble()); put("outY", kf.handleOut.y.toDouble())
                                    })
                                }
                            })
                        })
                    }
                })
                if (t.quatRotationKeys.isNotEmpty()) {
                    put("quatKeys", JSONArray().apply {
                        t.quatRotationKeys.forEach { q ->
                            put(JSONObject().apply {
                                put("id", q.id); put("frame", q.frame.toDouble())
                                put("qx", q.qx.toDouble()); put("qy", q.qy.toDouble())
                                put("qz", q.qz.toDouble()); put("qw", q.qw.toDouble())
                                put("interp", q.interpolation.name)
                            })
                        }
                    })
                }
            })
        }
    }

    private fun decodeTracks(arr: JSONArray?): List<AnimationTrack> {
        if (arr == null) return emptyList()
        return List(arr.length()) { ti ->
            val o = arr.getJSONObject(ti)
            val chArr = o.optJSONArray("channels") ?: JSONArray()
            val channels = List(chArr.length()) { ci ->
                val co = chArr.getJSONObject(ci)
                val kfArr = co.optJSONArray("keyframes") ?: JSONArray()
                val kfs = List(kfArr.length()) { ki ->
                    val ko = kfArr.getJSONObject(ki)
                    AnimationKeyframe(
                        id = ko.getString("id"),
                        frame = ko.optDouble("frame", 1.0).toFloat(),
                        value = ko.optDouble("value", 0.0).toFloat(),
                        interpolation = enumOrDefault(ko.optString("interp"), KeyframeInterpolationType.BEZIER),
                        handleMode = enumOrDefault(ko.optString("hMode"), TangentHandleMode.AUTO),
                        handleIn = BezierHandle(ko.optDouble("inX", -3.0).toFloat(), ko.optDouble("inY", 0.0).toFloat()),
                        handleOut = BezierHandle(ko.optDouble("outX", 3.0).toFloat(), ko.optDouble("outY", 0.0).toFloat())
                    )
                }
                AnimationChannel(
                    id = co.getString("id"),
                    property = enumOrDefault(co.optString("property"), AnimationProperty.LOC_X),
                    subTargetId = co.optString("subTargetId", "").takeIf { it.isNotEmpty() && it != "null" },
                    keyframes = kfs,
                    preExtrapolation = enumOrDefault(co.optString("preExtrap"), ExtrapolationMode.CONSTANT),
                    postExtrapolation = enumOrDefault(co.optString("postExtrap"), ExtrapolationMode.CONSTANT),
                    visible = co.optBoolean("visible", true),
                    muted = co.optBoolean("muted", false),
                    locked = co.optBoolean("locked", false),
                    solo = co.optBoolean("solo", false),
                    colorArgb = co.optLong("colorArgb", 0xFF38BDF8L)
                )
            }
            val qArr = o.optJSONArray("quatKeys") ?: JSONArray()
            val quats = List(qArr.length()) { qi ->
                val qo = qArr.getJSONObject(qi)
                QuaternionKeyframe(
                    id = qo.getString("id"),
                    frame = qo.optDouble("frame", 1.0).toFloat(),
                    qx = qo.optDouble("qx", 0.0).toFloat(),
                    qy = qo.optDouble("qy", 0.0).toFloat(),
                    qz = qo.optDouble("qz", 0.0).toFloat(),
                    qw = qo.optDouble("qw", 1.0).toFloat(),
                    interpolation = enumOrDefault(qo.optString("interp"), KeyframeInterpolationType.LINEAR)
                )
            }
            AnimationTrack(
                id = o.getString("id"),
                name = o.optString("name", "Track_${ti + 1}"),
                targetKind = enumOrDefault(o.optString("targetKind"), AnimationTargetKind.OBJECT),
                targetObjectId = o.getString("targetObjectId"),
                targetBoneId = o.optString("targetBoneId", "").takeIf { it.isNotEmpty() && it != "null" },
                channels = channels,
                quatRotationKeys = quats,
                useQuaternionRotation = o.optBoolean("useQuat", false),
                muted = o.optBoolean("muted", false),
                locked = o.optBoolean("locked", false),
                expanded = o.optBoolean("expanded", true)
            )
        }
    }

    fun encodePoseLibrary(poses: List<PoseAsset>): JSONArray = JSONArray().apply {
        poses.forEach { p ->
            put(JSONObject().apply {
                put("id", p.id); put("name", p.name); put("category", p.category)
                put("profile", p.armatureProfile.name); put("createdAt", p.createdAt)
                put("bones", JSONArray().apply {
                    p.bones.forEach { b ->
                        put(JSONObject().apply {
                            put("boneId", b.boneId); put("boneName", b.boneName)
                            put("lx", b.locX.toDouble()); put("ly", b.locY.toDouble()); put("lz", b.locZ.toDouble())
                            put("rx", b.rotX.toDouble()); put("ry", b.rotY.toDouble()); put("rz", b.rotZ.toDouble())
                            put("sx", b.scaleX.toDouble()); put("sy", b.scaleY.toDouble()); put("sz", b.scaleZ.toDouble())
                            put("ikFk", b.ikFkBlend.toDouble())
                        })
                    }
                })
            })
        }
    }

    fun decodePoseLibrary(arr: JSONArray?): List<PoseAsset> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val bArr = o.optJSONArray("bones") ?: JSONArray()
            PoseAsset(
                id = o.getString("id"),
                name = o.optString("name", "Pose_${i + 1}"),
                category = o.optString("category", "General"),
                armatureProfile = enumOrDefault(o.optString("profile"), SkeletonProfile.HUMAN),
                createdAt = o.optLong("createdAt", 0L),
                bones = List(bArr.length()) { bi ->
                    val bo = bArr.getJSONObject(bi)
                    BonePoseSnapshot(
                        boneId = bo.getString("boneId"),
                        boneName = bo.optString("boneName", "Bone"),
                        locX = bo.optDouble("lx", 0.0).toFloat(),
                        locY = bo.optDouble("ly", 0.0).toFloat(),
                        locZ = bo.optDouble("lz", 0.0).toFloat(),
                        rotX = bo.optDouble("rx", 0.0).toFloat(),
                        rotY = bo.optDouble("ry", 0.0).toFloat(),
                        rotZ = bo.optDouble("rz", 0.0).toFloat(),
                        scaleX = bo.optDouble("sx", 1.0).toFloat(),
                        scaleY = bo.optDouble("sy", 1.0).toFloat(),
                        scaleZ = bo.optDouble("sz", 1.0).toFloat(),
                        ikFkBlend = bo.optDouble("ikFk", 1.0).toFloat()
                    )
                }
            )
        }
    }

    fun encodeRetargetProfiles(profiles: List<RetargetProfile>): JSONArray = JSONArray().apply {
        profiles.forEach { rp ->
            put(JSONObject().apply {
                put("id", rp.id); put("name", rp.name); put("sourceLabel", rp.sourceLabel)
                put("targetArmatureId", rp.targetArmatureId)
                put("hipHeightRatio", rp.hipHeightRatio.toDouble()); put("preserveRootMotion", rp.preserveRootMotion)
                put("mappings", JSONArray().apply {
                    rp.mappings.forEach { m ->
                        put(JSONObject().apply {
                            put("src", m.sourceBoneName); put("tgtId", m.targetBoneId ?: JSONObject.NULL)
                            put("tgtName", m.targetBoneName ?: JSONObject.NULL)
                            put("tag", m.canonicalTag?.name ?: JSONObject.NULL)
                            put("conf", m.confidence.toDouble()); put("manual", m.manualOverride)
                        })
                    }
                })
            })
        }
    }

    fun decodeRetargetProfiles(arr: JSONArray?): List<RetargetProfile> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val mArr = o.optJSONArray("mappings") ?: JSONArray()
            RetargetProfile(
                id = o.getString("id"),
                name = o.optString("name", "Profile_${i + 1}"),
                sourceLabel = o.optString("sourceLabel", "BVH/External"),
                targetArmatureId = o.optString("targetArmatureId", ""),
                hipHeightRatio = o.optDouble("hipHeightRatio", 1.0).toFloat(),
                preserveRootMotion = o.optBoolean("preserveRootMotion", true),
                mappings = List(mArr.length()) { mi ->
                    val mo = mArr.getJSONObject(mi)
                    val tagStr = mo.optString("tag", "")
                    BoneMappingEntry(
                        sourceBoneName = mo.getString("src"),
                        targetBoneId = mo.optString("tgtId", "").takeIf { it.isNotEmpty() && it != "null" },
                        targetBoneName = mo.optString("tgtName", "").takeIf { it.isNotEmpty() && it != "null" },
                        canonicalTag = if (tagStr.isNotEmpty() && tagStr != "null") runCatching { HumanoidCanonicalBone.valueOf(tagStr) }.getOrNull() else null,
                        confidence = mo.optDouble("conf", 1.0).toFloat(),
                        manualOverride = mo.optBoolean("manual", false)
                    )
                }
            )
        }
    }

    fun encodeMechanicalDrivers(drivers: List<MechanicalDriverSpec>): JSONArray = JSONArray().apply {
        drivers.forEach { d ->
            put(JSONObject().apply {
                put("id", d.id); put("name", d.name); put("kind", d.kind.name)
                put("targetObjectId", d.targetObjectId); put("targetBoneId", d.targetBoneId ?: JSONObject.NULL)
                put("driverSourceObjectId", d.driverSourceObjectId ?: JSONObject.NULL)
                put("axis", d.axis); put("wheelRadius", d.wheelRadiusMeters.toDouble())
                put("steerAngle", d.steeringAngleDeg.toDouble()); put("suspTravel", d.suspensionTravelMeters.toDouble())
                put("minLimit", d.minLimit.toDouble()); put("maxLimit", d.maxLimit.toDouble())
                put("rpm", d.rpmOrSpeed.toDouble()); put("val", d.currentValue.toDouble())
                put("enabled", d.enabled); put("syncPath", d.syncFollowPath)
            })
        }
    }

    fun decodeMechanicalDrivers(arr: JSONArray?): List<MechanicalDriverSpec> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            MechanicalDriverSpec(
                id = o.getString("id"),
                name = o.optString("name", "Driver_${i + 1}"),
                kind = enumOrDefault(o.optString("kind"), MechanicalDriverKind.WHEEL_SPIN),
                targetObjectId = o.getString("targetObjectId"),
                targetBoneId = o.optString("targetBoneId", "").takeIf { it.isNotEmpty() && it != "null" },
                driverSourceObjectId = o.optString("driverSourceObjectId", "").takeIf { it.isNotEmpty() && it != "null" },
                axis = o.optString("axis", "X"),
                wheelRadiusMeters = o.optDouble("wheelRadius", 0.34).toFloat(),
                steeringAngleDeg = o.optDouble("steerAngle", 0.0).toFloat(),
                suspensionTravelMeters = o.optDouble("suspTravel", 0.08).toFloat(),
                minLimit = o.optDouble("minLimit", -35.0).toFloat(),
                maxLimit = o.optDouble("maxLimit", 35.0).toFloat(),
                rpmOrSpeed = o.optDouble("rpm", 120.0).toFloat(),
                currentValue = o.optDouble("val", 0.0).toFloat(),
                enabled = o.optBoolean("enabled", true),
                syncFollowPath = o.optBoolean("syncPath", false)
            )
        }
    }

    fun encodeStateMachine(sm: AnimationStateMachine): JSONObject = JSONObject().apply {
        put("id", sm.id); put("name", sm.name); put("enabled", sm.enabled)
        put("entryStateId", sm.entryStateId ?: JSONObject.NULL)
        put("activeStateId", sm.activeStateId ?: JSONObject.NULL)
        put("states", JSONArray().apply {
            sm.states.forEach { st ->
                put(JSONObject().apply {
                    put("id", st.id); put("name", st.name); put("clipId", st.clipId)
                    put("speed", st.speed.toDouble()); put("loop", st.loop)
                    put("posX", st.posX.toDouble()); put("posY", st.posY.toDouble())
                })
            }
        })
        put("transitions", JSONArray().apply {
            sm.transitions.forEach { tr ->
                put(JSONObject().apply {
                    put("id", tr.id); put("from", tr.fromStateId); put("to", tr.toStateId)
                    put("blend", tr.blendDurationSec.toDouble())
                    put("hasExit", tr.hasExitTime); put("exitNorm", tr.exitTimeNormalized.toDouble())
                    put("conditions", JSONArray().apply {
                        tr.conditions.forEach { c ->
                            put(JSONObject().apply {
                                put("paramId", c.parameterId); put("op", c.op.name); put("thresh", c.threshold.toDouble())
                            })
                        }
                    })
                })
            }
        })
        put("parameters", JSONArray().apply {
            sm.parameters.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id); put("name", p.name); put("type", p.type.name)
                    put("floatVal", p.floatValue.toDouble()); put("boolVal", p.boolValue)
                })
            }
        })
    }

    fun decodeStateMachine(o: JSONObject?): AnimationStateMachine {
        if (o == null) return AnimationStateMachine()
        val stArr = o.optJSONArray("states") ?: JSONArray()
        val trArr = o.optJSONArray("transitions") ?: JSONArray()
        val pArr = o.optJSONArray("parameters") ?: JSONArray()
        return AnimationStateMachine(
            id = o.optString("id", "sm_main"),
            name = o.optString("name", "Character Controller"),
            enabled = o.optBoolean("enabled", false),
            entryStateId = o.optString("entryStateId", "").takeIf { it.isNotEmpty() && it != "null" },
            activeStateId = o.optString("activeStateId", "").takeIf { it.isNotEmpty() && it != "null" },
            states = List(stArr.length()) { i ->
                val s = stArr.getJSONObject(i)
                AnimStateNode(
                    id = s.getString("id"),
                    name = s.optString("name", "State_$i"),
                    clipId = s.getString("clipId"),
                    speed = s.optDouble("speed", 1.0).toFloat(),
                    loop = s.optBoolean("loop", true),
                    posX = s.optDouble("posX", 0.0).toFloat(),
                    posY = s.optDouble("posY", 0.0).toFloat()
                )
            },
            transitions = List(trArr.length()) { i ->
                val t = trArr.getJSONObject(i)
                val cArr = t.optJSONArray("conditions") ?: JSONArray()
                AnimStateTransition(
                    id = t.getString("id"),
                    fromStateId = t.getString("from"),
                    toStateId = t.getString("to"),
                    blendDurationSec = t.optDouble("blend", 0.25).toFloat(),
                    hasExitTime = t.optBoolean("hasExit", false),
                    exitTimeNormalized = t.optDouble("exitNorm", 0.9).toFloat(),
                    conditions = List(cArr.length()) { ci ->
                        val c = cArr.getJSONObject(ci)
                        AnimTransitionCondition(
                            parameterId = c.getString("paramId"),
                            op = enumOrDefault(c.optString("op"), AnimComparisonOp.GREATER),
                            threshold = c.optDouble("thresh", 0.1).toFloat()
                        )
                    }
                )
            },
            parameters = if (pArr.length() == 0) AnimationStateMachine().parameters else List(pArr.length()) { i ->
                val p = pArr.getJSONObject(i)
                AnimParameter(
                    id = p.getString("id"),
                    name = p.optString("name", "Param_$i"),
                    type = enumOrDefault(p.optString("type"), AnimParamType.FLOAT),
                    floatValue = p.optDouble("floatVal", 0.0).toFloat(),
                    boolValue = p.optBoolean("boolVal", false)
                )
            }
        )
    }

    fun encodeAnimPreferences(p: AnimTimelinePreferences): JSONObject = JSONObject().apply {
        put("playbackSpeed", p.playbackSpeed.toDouble())
        put("autoKeyEnabled", p.autoKeyEnabled)
        put("showSecondsInRuler", p.showSecondsInRuler)
        put("showMotionArcs", p.showMotionArcs)
        put("enableSnapToFrames", p.enableSnapToFrames)
        put("previewAudioScrub", p.previewAudioScrub)
        put("liveRetargetingScale", p.liveRetargetingScale.toDouble())
    }

    fun decodeAnimPreferences(o: JSONObject?): AnimTimelinePreferences {
        if (o == null) return AnimTimelinePreferences()
        return AnimTimelinePreferences(
            playbackSpeed = o.optDouble("playbackSpeed", 1.0).toFloat(),
            autoKeyEnabled = o.optBoolean("autoKeyEnabled", false),
            showSecondsInRuler = o.optBoolean("showSecondsInRuler", false),
            showMotionArcs = o.optBoolean("showMotionArcs", false),
            enableSnapToFrames = o.optBoolean("enableSnapToFrames", true),
            previewAudioScrub = o.optBoolean("previewAudioScrub", true),
            liveRetargetingScale = o.optDouble("liveRetargetingScale", 1.0).toFloat()
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T {
        if (name.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }

    private fun floatsToB64(arr: FloatArray): String {
        val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.asFloatBuffer().put(arr)
        return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
    }

    private fun b64ToFloats(b64: String): FloatArray {
        val raw = Base64.decode(b64, Base64.DEFAULT)
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(raw.size / 4)
        bb.asFloatBuffer().get(out)
        return out
    }

    private fun intsToB64(arr: IntArray): String {
        val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.asIntBuffer().put(arr)
        return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
    }

    private fun b64ToInts(b64: String): IntArray {
        val raw = Base64.decode(b64, Base64.DEFAULT)
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val out = IntArray(raw.size / 4)
        bb.asIntBuffer().get(out)
        return out
    }
}
