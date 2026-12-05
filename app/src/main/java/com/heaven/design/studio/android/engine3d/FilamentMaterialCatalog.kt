package com.heaven.design.studio.android.engine3d

import com.google.android.filament.Engine
import com.google.android.filament.Filament
import com.google.android.filament.Material
import com.google.android.filament.filamat.MaterialBuilder
import com.heaven.design.studio.android.diagnostics.PerformanceDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Compiles and caches Google Filament OpenGL ES 3.0 material payloads once per process,
 * keeping viewport initialization fast and memory-lightweight across project switches.
 */
object FilamentMaterialCatalog {

    private val nativeInitialized = AtomicBoolean(false)

    @Volatile
    private var compiledPayloads: Payloads? = null

    private class Payloads(
        val pbrOpaque: ByteArray,
        val pbrDoubleSided: ByteArray,
        val pbrTransparent: ByteArray,
        val unlitLine: ByteArray,
        val unlitPoint: ByteArray
    )

    fun isWarmed(): Boolean = compiledPayloads != null

    fun prewarmPayloads() {
        getOrBuildPayloads()
    }

    suspend fun prewarmPayloadsAsync() {
        if (compiledPayloads != null) return
        withContext(Dispatchers.Default) {
            getOrBuildPayloads()
        }
    }

    fun ensureNativeInitialized() {
        if (nativeInitialized.compareAndSet(false, true)) {
            PerformanceDiagnostics.noteSlowCallIfMainThread("Filament.NativeInit")
            Filament.init()
            MaterialBuilder.init()
        }
    }

    private fun getOrBuildPayloads(): Payloads {
        compiledPayloads?.let { return it }
        synchronized(this) {
            compiledPayloads?.let { return it }
            PerformanceDiagnostics.noteSlowCallIfMainThread("FilamentMaterialCatalog.CompileShaders")
            ensureNativeInitialized()

            val pbrShader = """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    vec4 vc = getColor();
                    vec3 vcLinear = pow(max(vc.rgb, vec3(0.0)), vec3(2.2));
                    vec3 linearFactor = mix(vec3(1.0), vcLinear, materialParams.useVertexColor);
                    vec4 bc = vec4(materialParams.baseColorFactor.rgb * linearFactor, materialParams.baseColorFactor.a);
                    material.baseColor = bc;
                    material.metallic = clamp(materialParams.metallicFactor, 0.0, 1.0);
                    material.roughness = clamp(materialParams.roughnessFactor, 0.08, 1.0);
                    material.reflectance = 0.5;
                }
            """.trimIndent()

            val pbrTransparentShader = """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    vec4 vc = getColor();
                    vec3 vcLinear = pow(max(vc.rgb, vec3(0.0)), vec3(2.2));
                    vec3 linearFactor = mix(vec3(1.0), vcLinear, materialParams.useVertexColor);
                    float a = clamp(materialParams.baseColorFactor.a, 0.0, 1.0);
                    vec3 rgb = materialParams.baseColorFactor.rgb * linearFactor;
                    material.baseColor = vec4(rgb * a, a);
                    material.metallic = clamp(materialParams.metallicFactor, 0.0, 1.0);
                    material.roughness = clamp(materialParams.roughnessFactor, 0.08, 1.0);
                    material.reflectance = 0.5;
                }
            """.trimIndent()

            val unlitLineShader = """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    vec4 vc = getColor();
                    vec3 vcLin = pow(max(vc.rgb, vec3(0.0)), vec3(2.2));
                    vec4 tinted = materialParams.tintColor * mix(vec4(1.0), vec4(vcLin, vc.a), materialParams.useVertexColor);
                    material.baseColor = vec4(tinted.rgb * tinted.a, tinted.a);
                }
            """.trimIndent()

            val unlitPointVertexShader = """
                void materialVertex(inout MaterialVertexInputs material) {
                    gl_PointSize = 9.0;
                }
            """.trimIndent()

            fun buildBytes(configure: MaterialBuilder.() -> Unit): ByteArray {
                val pkg = MaterialBuilder()
                    .platform(MaterialBuilder.Platform.MOBILE)
                    .targetApi(MaterialBuilder.TargetApi.OPENGL)
                    .optimization(MaterialBuilder.Optimization.PERFORMANCE)
                    .apply(configure)
                    .build()
                val buf = pkg.buffer
                val bytes = ByteArray(buf.remaining())
                buf.get(bytes)
                return bytes
            }

            fun MaterialBuilder.configurePbrCommon(materialName: String, shaderCode: String) {
                name(materialName)
                shading(MaterialBuilder.Shading.LIT)
                require(MaterialBuilder.VertexAttribute.COLOR)
                uniformParameter(MaterialBuilder.UniformType.FLOAT4, "baseColorFactor")
                uniformParameter(MaterialBuilder.UniformType.FLOAT, "metallicFactor")
                uniformParameter(MaterialBuilder.UniformType.FLOAT, "roughnessFactor")
                uniformParameter(MaterialBuilder.UniformType.FLOAT, "useVertexColor")
                specularAntiAliasing(true)
                material(shaderCode)
            }

            val opaque = buildBytes {
                configurePbrCommon("HeavenPbrOpaque", pbrShader)
                blending(MaterialBuilder.BlendingMode.OPAQUE)
                culling(MaterialBuilder.CullingMode.BACK)
            }

            val doubleSided = buildBytes {
                configurePbrCommon("HeavenPbrDoubleSided", pbrShader)
                blending(MaterialBuilder.BlendingMode.OPAQUE)
                culling(MaterialBuilder.CullingMode.NONE)
                doubleSided(true)
            }

            val transparent = buildBytes {
                configurePbrCommon("HeavenPbrTransparent", pbrTransparentShader)
                blending(MaterialBuilder.BlendingMode.TRANSPARENT)
                culling(MaterialBuilder.CullingMode.NONE)
                doubleSided(true)
            }

            val unlitLine = buildBytes {
                name("HeavenUnlitLine")
                shading(MaterialBuilder.Shading.UNLIT)
                blending(MaterialBuilder.BlendingMode.TRANSPARENT)
                culling(MaterialBuilder.CullingMode.NONE)
                require(MaterialBuilder.VertexAttribute.COLOR)
                uniformParameter(MaterialBuilder.UniformType.FLOAT4, "tintColor")
                uniformParameter(MaterialBuilder.UniformType.FLOAT, "useVertexColor")
                material(unlitLineShader)
            }

            val unlitPoint = buildBytes {
                name("HeavenUnlitPoint")
                shading(MaterialBuilder.Shading.UNLIT)
                blending(MaterialBuilder.BlendingMode.TRANSPARENT)
                culling(MaterialBuilder.CullingMode.NONE)
                require(MaterialBuilder.VertexAttribute.COLOR)
                uniformParameter(MaterialBuilder.UniformType.FLOAT4, "tintColor")
                uniformParameter(MaterialBuilder.UniformType.FLOAT, "useVertexColor")
                materialVertex(unlitPointVertexShader)
                material(unlitLineShader)
            }

            return Payloads(opaque, doubleSided, transparent, unlitLine, unlitPoint).also {
                compiledPayloads = it
            }
        }
    }

    fun instantiateForEngine(engine: Engine): EngineMaterials {
        val payloads = getOrBuildPayloads()
        fun load(bytes: ByteArray): Material {
            val direct = ByteBuffer.allocateDirect(bytes.size).apply {
                put(bytes)
                flip()
            }
            return Material.Builder().payload(direct, direct.remaining()).build(engine)
        }
        return EngineMaterials(
            engine = engine,
            pbrOpaque = load(payloads.pbrOpaque),
            pbrDoubleSided = load(payloads.pbrDoubleSided),
            pbrTransparent = load(payloads.pbrTransparent),
            unlitLine = load(payloads.unlitLine),
            unlitPoint = load(payloads.unlitPoint)
        )
    }

    class EngineMaterials(
        private val engine: Engine,
        val pbrOpaque: Material,
        val pbrDoubleSided: Material,
        val pbrTransparent: Material,
        val unlitLine: Material,
        val unlitPoint: Material
    ) {
        fun destroy() {
            engine.destroyMaterial(pbrOpaque)
            engine.destroyMaterial(pbrDoubleSided)
            engine.destroyMaterial(pbrTransparent)
            engine.destroyMaterial(unlitLine)
            engine.destroyMaterial(unlitPoint)
        }
    }
}
