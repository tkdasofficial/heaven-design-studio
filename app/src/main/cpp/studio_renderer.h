#pragma once

#include "gl_context.h"
#include "math_types.h"
#include "mesh_gpu_cache.h"
#include "shader_program.h"

#include <GLES3/gl3.h>
#include <android/native_window.h>
#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <deque>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_set>
#include <vector>

namespace heaven {

struct RenderBatchCommand {
    std::string meshSignature;
    int32_t instanceCount = 0;
    uint32_t matrixFloatOffset = 0; // offset into frame.instanceMatrices (16 floats per instance)

    float baseColorR = 0.76f;
    float baseColorG = 0.78f;
    float baseColorB = 0.80f;
    float alpha = 1.0f;
    float metallic = 0.08f;
    float roughness = 0.48f;
    float emissionR = 0.0f;
    float emissionG = 0.0f;
    float emissionB = 0.0f;
    float useVertexColor = 1.0f;

    bool drawTriangles = true;
    bool isTransparent = false;
    bool doubleSided = false;
    bool castShadows = true;

    bool drawWire = false;
    float wireR = 1.0f;
    float wireG = 1.0f;
    float wireB = 1.0f;
    float wireA = 0.94f;

    bool drawPoints = false;
    bool drawNormals = false;
};

struct RenderFramePacket {
    uint64_t sequence = 0;
    int32_t qualityTier = 1; // 0 = LOW_BATTERY, 1 = BALANCED, 2 = HIGH
    int32_t displayMode = 1; // 0 = WIREFRAME, 1 = SOLID, 2 = MATERIAL, 3 = RENDERED, 4 = X_RAY
    float resolutionScale = 1.0f;

    float bgR = 0.188f;
    float bgG = 0.188f;
    float bgB = 0.188f;

    float viewMatrix[16]{};
    float projMatrix[16]{};
    float cameraEyeRel[3]{0.0f, 3.0f, 6.0f};
    float cameraTargetRel[3]{0.0f, 0.0f, 0.0f};
    double cameraTargetWorldX = 0.0;
    double cameraTargetWorldZ = 0.0;
    double originX = 0.0;
    double originY = 0.0;
    double originZ = 0.0;
    double cameraDistance = 7.5;

    float keyLightDir[3]{-0.46f, -0.78f, -0.42f};
    float ambientStrength = 0.45f;

    bool showGrid = true;
    bool showAxes = true;
    bool showGizmo = false;
    float gizmoPos[3]{0.0f, 0.0f, 0.0f};
    float gizmoScale = 1.0f;

    int32_t meshCacheLimit = 64;

    std::vector<RenderBatchCommand> batches;
    std::vector<float> instanceMatrices;
};

class StudioRenderer {
public:
    StudioRenderer();
    ~StudioRenderer();

    StudioRenderer(const StudioRenderer&) = delete;
    StudioRenderer& operator=(const StudioRenderer&) = delete;

    void setSurface(ANativeWindow* window);
    void clearSurface();
    void onViewportResized(int width, int height);
    void setPaused(bool paused);

    std::vector<bool> findMissingMeshes(const std::vector<std::string>& signatures);
    void queueMeshUpload(PendingMeshData&& mesh);
    void submitFrame(RenderFramePacket&& packet);

    void shutdown();

    bool hasPresentedFirstFrame() const { return firstFramePresented_.load(std::memory_order_acquire); }
    int64_t lastFrameRenderUs() const { return lastFrameRenderUs_.load(std::memory_order_acquire); }

private:
    void renderLoop();
    bool ensureGlResources();
    void destroyGlResources();
    void ensureFramebuffers(int width, int height, float resScale, int qualityTier);
    void destroyFramebuffers();
    void ensureShadowMap(int size);
    void destroyShadowMap();

    void processPendingMeshes(size_t maxUploadsPerFrame, int cacheLimit);
    void renderFrameInternal(const RenderFramePacket& frame);
    void updateGridGeometry(const RenderFramePacket& frame);
    void updateAxesGeometry(const RenderFramePacket& frame);

    void uploadInstanceMatrices(const float* data, int32_t instanceCount);

    // Synchronization
    std::mutex mutex_;
    std::condition_variable cv_;
    std::condition_variable surfaceSyncCv_;
    std::thread thread_;

    bool running_ = false;
    bool paused_ = false;
    bool surfaceChanged_ = false;
    bool surfaceClearRequested_ = false;
    ANativeWindow* pendingWindow_ = nullptr;
    ANativeWindow* activeWindow_ = nullptr;
    int pendingWidth_ = 1;
    int pendingHeight_ = 1;

    bool framePending_ = false;
    RenderFramePacket latestFrame_;
    bool hasLatestFrame_ = false;

    std::deque<PendingMeshData> pendingMeshes_;
    std::unordered_set<std::string> knownMeshSigs_;

    std::atomic<bool> firstFramePresented_{false};
    std::atomic<int64_t> lastFrameRenderUs_{0};

    // GL-thread-only state
    GlContext gl_;
    bool glResourcesReady_ = false;

    ShaderProgram pbrShader_;
    ShaderProgram shadowShader_;
    ShaderProgram unlitShader_;
    ShaderProgram resolveShader_;

    // Cached Uniform Locations - PBR
    GLint pbrViewLoc_ = -1;
    GLint pbrProjLoc_ = -1;
    GLint pbrLightSpaceLoc_ = -1;
    GLint pbrCamPosLoc_ = -1;
    GLint pbrKeyDirLoc_ = -1;
    GLint pbrKeyColLoc_ = -1;
    GLint pbrFillDirLoc_ = -1;
    GLint pbrFillColLoc_ = -1;
    GLint pbrRimDirLoc_ = -1;
    GLint pbrRimColLoc_ = -1;
    GLint pbrAmbientLoc_ = -1;
    GLint pbrShadowsEnabledLoc_ = -1;
    GLint pbrShadowMapLoc_ = -1;
    GLint pbrShadowTexelLoc_ = -1;
    GLint pbrBaseColorLoc_ = -1;
    GLint pbrMetallicLoc_ = -1;
    GLint pbrRoughnessLoc_ = -1;
    GLint pbrEmissionLoc_ = -1;
    GLint pbrUseVcLoc_ = -1;
    GLint pbrDoubleSidedLoc_ = -1;

    // Cached Uniform Locations - Shadow
    GLint shadowLightSpaceLoc_ = -1;

    // Cached Uniform Locations - Unlit
    GLint unlitViewLoc_ = -1;
    GLint unlitProjLoc_ = -1;
    GLint unlitModelLoc_ = -1;
    GLint unlitUseInstLoc_ = -1;
    GLint unlitTintLoc_ = -1;
    GLint unlitUseVcLoc_ = -1;
    GLint unlitPointSizeLoc_ = -1;

    // Cached Uniform Locations - Resolve/FXAA
    GLint resolveTexLoc_ = -1;
    GLint resolveTexelLoc_ = -1;
    GLint resolveFxaaLoc_ = -1;

    MeshGpuCache meshCache_;
    GLuint instanceVbo_ = 0;

    // Offscreen MSAA + Resolve FBO
    GLuint msaaFbo_ = 0;
    GLuint msaaColorRb_ = 0;
    GLuint msaaDepthRb_ = 0;
    GLuint resolveFbo_ = 0;
    GLuint resolveColorTex_ = 0;
    GLuint resolveDepthRb_ = 0;
    int fboW_ = 0;
    int fboH_ = 0;
    int fboSamples_ = 0;
    bool offscreenAvailable_ = false;

    GLuint quadVao_ = 0;
    GLuint quadVbo_ = 0;

    // Shadow Map FBO
    GLuint shadowFbo_ = 0;
    GLuint shadowTex_ = 0;
    int shadowSize_ = 0;
    bool shadowAvailable_ = false;

    // Dynamic Grid, Axes & Gizmo Geometry
    static constexpr int kGridRange = 10;
    static constexpr int kGridSegmentsPerLine = 8;
    static constexpr int kGridLineCount = (kGridRange * 2 + 1) * 2;
    static constexpr int kGridMaxVerts = kGridLineCount * kGridSegmentsPerLine * 2;

    GLuint gridVao_ = 0;
    GLuint gridPosVbo_ = 0;
    GLuint gridColVbo_ = 0;
    std::vector<float> gridPosScratch_;
    std::vector<uint8_t> gridColScratch_;
    double lastGridStep_ = -1.0;
    float lastGridSnapX_ = 1e30f;
    float lastGridSnapZ_ = 1e30f;
    float lastGridYPlane_ = 1e30f;

    GLuint axesVao_ = 0;
    GLuint axesPosVbo_ = 0;
    GLuint axesColVbo_ = 0;
    float axesPosScratch_[8 * 3]{};
    uint8_t axesColScratch_[8 * 4]{};
    float lastAxesSnapX_ = 1e30f;
    float lastAxesSnapZ_ = 1e30f;
    float lastAxesYPlane_ = 1e30f;
    double lastAxesOriginX_ = 1e30;
    double lastAxesOriginZ_ = 1e30;
    float lastAxesSpan_ = -1.0f;

    GLuint gizmoVao_ = 0;
    GLuint gizmoPosVbo_ = 0;
    GLuint gizmoColVbo_ = 0;
};

} // namespace heaven
